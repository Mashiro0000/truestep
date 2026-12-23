package com.truestep.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.FileProvider
import com.truestep.core.SensorInfo
import com.truestep.core.SensorReport
import java.io.File
import java.time.OffsetDateTime

/** Reads the list only. It starts no sensor, so it needs no permission. */
fun readSensorReport(context: Context): SensorReport {
    val now = OffsetDateTime.now()
    val sensors = context.getSystemService(SensorManager::class.java).getSensorList(Sensor.TYPE_ALL)
    return SensorReport(
        exportedAtUtcMs = now.toInstant().toEpochMilli(),
        zoneOffsetMinutes = now.offset.totalSeconds / 60,
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        androidVersion = Build.VERSION.RELEASE,
        sdk = Build.VERSION.SDK_INT,
        securityPatch = Build.VERSION.SECURITY_PATCH,
        appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        sensors = sensors.map {
            SensorInfo(
                name = it.name,
                vendor = it.vendor,
                type = it.type,
                typeName = it.stringType.orEmpty(),
                resolution = it.resolution,
                // Android caps motion sensors at 200 Hz (5000 µs) here; the chip may be faster.
                minDelayUs = it.minDelay,
                powerMa = it.power,
                fifoMaxEvents = it.fifoMaxEventCount,
                fifoReservedEvents = it.fifoReservedEventCount,
                wakeUp = it.isWakeUpSensor,
            )
        },
    )
}

fun shareReport(context: Context, report: SensorReport) {
    val model = report.model.replace(Regex("[^A-Za-z0-9]+"), "_")
    val file = File(context.cacheDir, "export/sensors_$model.json")
    file.parentFile!!.mkdirs()
    file.writeText(report.toJson())
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/json")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(file.name, uri)
    context.startActivity(Intent.createChooser(send, "Export sensor list"))
}
