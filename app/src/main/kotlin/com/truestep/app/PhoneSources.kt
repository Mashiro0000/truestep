package com.truestep.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.health.connect.DeviceDataSource
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.StepsRecord
import android.os.Build
import android.os.OutcomeReceiver
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fitness.FitnessLocal
import com.google.android.gms.fitness.LocalRecordingClient
import com.google.android.gms.fitness.data.LocalDataType
import com.google.android.gms.fitness.data.LocalField
import com.google.android.gms.fitness.request.LocalDataReadRequest
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.truestep.core.Config
import com.truestep.core.syncWindows
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

const val GOOGLE_RECORDER = "B"
const val HEALTH_CONNECT = "C"

/** [problem] is null when the last read worked. */
data class SourceState(val checkedMs: Long?, val problem: String?)

/** Copies sources B and C into our database. They are never added to source A or to each other. */
object PhoneSources {
    val states = MutableStateFlow(emptyMap<String, SourceState>())

    /** Slow: call it off the main thread. */
    @SuppressLint("MissingPermission") // googleProblem() checks it before the recorder is opened.
    @Synchronized
    fun sync(context: Context) {
        copy(context, GOOGLE_RECORDER, googleProblem(context)) {
            val client = FitnessLocal.getLocalRecordingClient(context)
            // Safe to repeat. Never unsubscribe: the recorded steps would become unreachable.
            client.subscribe(LocalDataType.TYPE_STEP_COUNT_DELTA).await()
            return@copy { window -> readGoogle(client, window) }
        }
        copy(context, HEALTH_CONNECT, healthConnectProblem(context)) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) error("checked above")
            val origins = phoneOrigins(context)
            return@copy { window -> readHealthConnect(context, origins, window) }
        }
    }

    fun syncIfDue(context: Context) {
        val oldest = listOf(GOOGLE_RECORDER, HEALTH_CONNECT).minOf { prefs(context).getLong(copiedKey(it), 0) }
        if (System.currentTimeMillis() - oldest >= TimeUnit.HOURS.toMillis(Config.COPY_EVERY_HOURS)) sync(context)
    }

    private fun historyDays(source: String) = if (source == HEALTH_CONNECT) Config.PHONE_HISTORY_DAYS else Config.COPY_DAYS

    /** Holds the number of days, so asking for a longer history copies everything again. */
    private fun copiedKey(source: String) = "copied$source${historyDays(source)}"

    private fun copy(context: Context, source: String, problem: String?, open: () -> (LongRange) -> List<CopiedSteps>) {
        val last = prefs(context).getLong(copiedKey(source), 0)
        val now = System.currentTimeMillis()
        val result = if (problem != null) SourceState(last.takeIf { it > 0 }, problem) else try {
            val read = open()
            syncWindows(last, now, historyDays(source)).forEach { StepDatabase.dao(context).save(read(it)) }
            prefs(context).edit { putLong(copiedKey(source), now) }
            SourceState(now, null)
        } catch (e: Exception) {
            // Nothing is lost: both sources keep their data for days and the next copy starts from the same place.
            Log.w("TrueStep", "Could not read source $source", e)
            SourceState(last.takeIf { it > 0 }, "Could not read it just now. TrueStep will try again.")
        }
        states.update { it + (source to result) }
    }

    private fun googleProblem(context: Context): String? = when {
        !canReadSteps(context) -> "Start counting first, so TrueStep may read steps."
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context, LocalRecordingClient.LOCAL_RECORDING_CLIENT_MIN_VERSION_CODE) != ConnectionResult.SUCCESS ->
            "Not available. Google Play services is missing or too old."
        else -> null
    }

    private fun readGoogle(client: LocalRecordingClient, window: LongRange): List<CopiedSteps> {
        val request = LocalDataReadRequest.Builder()
            .aggregate(LocalDataType.TYPE_STEP_COUNT_DELTA)
            .bucketByTime(1, TimeUnit.MINUTES)
            .setTimeRange(window.first, window.last, TimeUnit.MILLISECONDS)
            .build()
        return client.readData(request).await().buckets.mapNotNull { bucket ->
            val steps = bucket.dataSets.flatMap { it.dataPoints }.sumOf { it.getValue(LocalField.FIELD_STEPS).asInt() }
            val start = bucket.getStartTime(TimeUnit.MILLISECONDS)
            if (steps == 0) null
            else copied(GOOGLE_RECORDER, "$start", start, bucket.getEndTime(TimeUnit.MILLISECONDS), steps.toLong())
        }
    }

    private fun healthConnectProblem(context: Context): String? = when {
        !hasHealthConnectSteps() -> "Not available. It needs Android 14 or newer with recent system updates."
        !canReadHealthConnect(context) -> "Needs your permission."
        else -> null
    }

    /** Only the phone's own steps, so nothing written by Google Fit or another app is counted. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun phoneOrigins(context: Context): List<DataOrigin> {
        // Steps from before June 2026 use "android". Newer ones use a name that differs on every phone.
        val old = DataOrigin.Builder().setPackageName("android").build()
        if (SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) < 22) return listOf(old)
        val current = await<DeviceDataSource> { healthConnect(context).getCurrentDeviceDataSource(Runnable::run, it) }
        return listOf(old, current.deviceDataOrigin)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun readHealthConnect(context: Context, origins: List<DataOrigin>, window: LongRange): List<CopiedSteps> {
        val found = mutableListOf<CopiedSteps>()
        var page = -1L
        do {
            val request = ReadRecordsRequestUsingFilters.Builder(StepsRecord::class.java)
                .setTimeRangeFilter(
                    TimeInstantRangeFilter.Builder()
                        .setStartTime(Instant.ofEpochMilli(window.first)).setEndTime(Instant.ofEpochMilli(window.last)).build(),
                )
                .apply { origins.forEach(::addDataOrigins) }
                .apply { if (page != -1L) setPageToken(page) }
                .build()
            val response = await<ReadRecordsResponse<StepsRecord>> { healthConnect(context).readRecords(request, Runnable::run, it) }
            response.records.mapTo(found) {
                copied(HEALTH_CONNECT, it.metadata.id, it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.count)
            }
            page = response.nextPageToken
        } while (page != -1L)
        return found
    }

    private fun copied(source: String, key: String, startMs: Long, endMs: Long, steps: Long) =
        CopiedSteps(source, key, startMs, endMs, zoneOffsetMinutes(startMs), steps, System.currentTimeMillis())

    private fun <T> Task<T>.await(): T = Tasks.await(this, 30, TimeUnit.SECONDS)

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun <T> await(call: (OutcomeReceiver<T, HealthConnectException>) -> Unit): T {
        val answer = CompletableFuture<T>()
        call(object : OutcomeReceiver<T, HealthConnectException> {
            override fun onResult(result: T) { answer.complete(result) }
            override fun onError(error: HealthConnectException) { answer.completeExceptionally(error) }
        })
        return answer.get(30, TimeUnit.SECONDS)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun healthConnect(context: Context) = context.getSystemService(HealthConnectManager::class.java)
}

fun hasHealthConnectSteps() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
    SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) >= 20

fun canReadHealthConnect(context: Context) =
    context.checkSelfPermission(HealthPermissions.READ_STEPS) == PackageManager.PERMISSION_GRANTED
