package com.truestep.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.edit
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.truestep.core.Config
import com.truestep.core.StepReading
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow

private const val HEARTBEAT = "heartbeat"

/** Holds the step counter open while the app is closed. This is source A. */
class StepService : Service(), SensorEventListener {
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    // One thread keeps the readings in order and off the main thread.
    private val writer = Executors.newSingleThreadExecutor()
    private val dao by lazy { StepDatabase.dao(this) }
    private val boot by lazy { bootCount(this) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(this, 1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
        } catch (e: RuntimeException) {
            // Android refused, for example because the permission was taken away. The heartbeat will show a gap.
            Log.w("TrueStep", "Could not start counting", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running.value) {
            val counter = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            running.value = counter != null && sensors.registerListener(this, counter, SensorManager.SENSOR_DELAY_NORMAL)
            // The chip stores step times while the phone sleeps, then hands them over together.
            stepDetector(sensors)?.let {
                sensors.registerListener(
                    this, it, SensorManager.SENSOR_DELAY_NORMAL, TimeUnit.MINUTES.toMicros(Config.STEP_TIME_DELAY_MINUTES).toInt(),
                )
            }
        }
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_STEP_DETECTOR) {
            val ageMs = (SystemClock.elapsedRealtimeNanos() - event.timestamp).coerceAtLeast(0) / 1_000_000
            val moment = StepMoment(boot, event.timestamp, System.currentTimeMillis() - ageMs)
            writer.execute { dao.insert(moment) }
            return
        }
        val reading = StepReading(boot, event.timestamp, event.values[0].toLong())
        val now = System.currentTimeMillis()
        writer.execute { dao.save(reading, now) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        sensors.unregisterListener(this)
        running.value = false
        writer.shutdown() // Readings already queued are still saved.
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("counting", "Step counting", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "counting")
            .setSmallIcon(R.drawable.ic_steps)
            .setContentTitle("Counting your steps")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        /** True while this process is listening to the step counter. */
        val running = MutableStateFlow(false)
    }
}

/** Runs about every 15 minutes, even if the service has died, so missing time can be seen. */
class HeartbeatWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val now = System.currentTimeMillis()
        val counting = StepService.running.value
        StepDatabase.dao(applicationContext)
            .insert(Heartbeat(wallMs = now, zoneOffsetMinutes = zoneOffsetMinutes(now), bootCount = bootCount(applicationContext), counting = counting))
        if (!counting) resumeCounting(applicationContext)
        PhoneSources.syncIfDue(applicationContext)
        return Result.success()
    }
}

/** After a phone restart or an app update. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) resumeCounting(context)
    }
}

/** Prefers the version that can wake a sleeping phone, so no step times are lost. */
fun stepDetector(sensors: SensorManager): Sensor? =
    sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR, true) ?: sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)

private fun bootCount(context: Context) = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)

internal fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

fun isCountingWanted(context: Context) = prefs(context).getBoolean("counting", false)

fun canReadSteps(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
    context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

fun turnCountingOn(context: Context) {
    prefs(context).edit { putBoolean("counting", true) }
    resumeCounting(context)
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        HEARTBEAT,
        ExistingPeriodicWorkPolicy.UPDATE,
        PeriodicWorkRequestBuilder<HeartbeatWorker>(Config.HEARTBEAT_MINUTES, TimeUnit.MINUTES).build(),
    )
}

fun turnCountingOff(context: Context) {
    prefs(context).edit { putBoolean("counting", false) }
    WorkManager.getInstance(context).cancelUniqueWork(HEARTBEAT)
    context.stopService(Intent(context, StepService::class.java))
}

fun resumeCounting(context: Context) {
    if (!isCountingWanted(context) || !canReadSteps(context)) return
    try {
        context.startForegroundService(Intent(context, StepService::class.java))
    } catch (e: IllegalStateException) {
        // Android 12+ often forbids this from the background. Opening the app starts it again.
        Log.w("TrueStep", "Could not resume counting", e)
    }
}
