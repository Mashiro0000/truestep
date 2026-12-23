package com.truestep.app

import android.Manifest
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.truestep.core.Gap
import com.truestep.core.Walk
import com.truestep.core.checkedShare
import com.truestep.core.possibleGaps
import com.truestep.core.quartersOfDay
import com.truestep.core.walks
import com.truestep.core.walksFromSpans
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private class Rhythms(val times: List<Long>, val walks: List<Walk>)

private fun rhythmsOf(dao: StepDao, date: LocalDate, zone: ZoneId): Flow<Rhythms> {
    val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val until = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return combine(dao.stepTimes(from, until), dao.historySpans(HEALTH_CONNECT, from, until)) { times, spans ->
        Rhythms(times, walksFromSpans(spans) + walks(times))
    }.flowOn(Dispatchers.Default)
}

/** Collects the saved data and gives it to the pages. */
@Composable
fun StepsScreen(hasStepCounter: Boolean, startPage: Int = 0, startView: Int = 0, onShowSensors: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val dao = remember { StepDatabase.dao(context) }
    // Ticks only while the screen is visible. Also moves the total on at midnight.
    val now by produceState(System.currentTimeMillis()) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val dayStart = remember(today, zone) { today.atStartOfDay(zone).toInstant().toEpochMilli() }
    val total by remember(dayStart) { dao.totalSince(dayStart) }.collectAsStateWithLifecycle(DayTotal(0, null))
    val historyStart = remember(dayStart) { today.minusDays(DAYS_SHOWN - 1L).atStartOfDay(zone).toInstant().toEpochMilli() }
    val quarters by remember(historyStart) { dao.quartersSince(HEALTH_CONNECT, historyStart) }.collectAsStateWithLifecycle(emptyList())
    val knownSince by remember { dao.knownSince(HEALTH_CONNECT) }.collectAsStateWithLifecycle(null)
    val countingSince by remember { dao.countingSince() }.collectAsStateWithLifecycle(null)
    val allBeats by remember(historyStart) { dao.heartbeatsSince(historyStart) }.collectAsStateWithLifecycle(emptyList())
    val rhythms by remember(today, zone) { rhythmsOf(dao, today, zone) }.collectAsStateWithLifecycle(Rhythms(emptyList(), emptyList()))
    val since = now / DateUtils.HOUR_IN_MILLIS * DateUtils.HOUR_IN_MILLIS - DateUtils.DAY_IN_MILLIS
    val beats by remember(since) { dao.heartbeatsSince(since) }.collectAsStateWithLifecycle(emptyList())
    val running by StepService.running.collectAsStateWithLifecycle()
    val gaps = possibleGaps(beats, now)
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        denied = !canReadSteps(context)
        if (!denied) turnCountingOn(context)
    }

    // While the screen is open, a second listener without delay makes the chip hand over each step at once.
    LifecycleStartEffect(running) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val hurry = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) = Unit
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (running) stepDetector(sensors)?.let { sensors.registerListener(hurry, it, SensorManager.SENSOR_DELAY_NORMAL) }
        onStopOrDispose { sensors.unregisterListener(hurry) }
    }
    CopyOtherCounters()

    val minute = now / DateUtils.MINUTE_IN_MILLIS
    val allGaps = remember(allBeats, minute) { possibleGaps(allBeats, now) }
    val days = remember(quarters, knownSince, allGaps, dayStart) {
        val known = quarters.groupBy { it.day }
        (DAYS_SHOWN - 1L downTo 0).map { back ->
            val day = today.minusDays(back)
            val steps = known[day.toEpochDay()].orEmpty().associate { it.quarter to it.steps }
            quartersOfDay(steps, day.atStartOfDay(zone).toInstant().toEpochMilli(), knownSince ?: Long.MAX_VALUE, now, allGaps)
        }
    }

    Pages(
        Activity(now, today, days, knownSince, countingSince, rhythms.times, rhythms.walks, allGaps, running),
        onStart = { ask.launch(permissionsToAsk()) },
        notice = {
            if (!hasStepCounter) Text("This phone has no step counter that TrueStep can read, so counting will not work.")
            if (denied) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TrueStep needs the Physical activity permission to read steps. Open settings, tap Permissions, then allow Physical activity.")
                OutlinedButton({
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text("Open settings") }
            }
        },
        startPage = startPage,
        startView = startView,
        walksOn = { date -> remember(date, zone) { rhythmsOf(dao, date, zone).map { it.walks } }.collectAsStateWithLifecycle(emptyList()).value },
    ) {
        ProofPage(total, dayStart, beats, gaps, now, running, { turnCountingOff(context) }, onShowSensors)
    }
}

/** What backs up the number, and what does not yet. */
@Composable
private fun ProofPage(
    total: DayTotal, dayStart: Long, beats: List<Long>, gaps: List<Gap>, now: Long, running: Boolean, onStop: () -> Unit, onShowSensors: () -> Unit,
) = HeadedPage("Proof") {
    val context = LocalContext.current
    fun time(ms: Long) = DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_TIME)
    fun dayAndTime(ms: Long) =
        DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL)

    val share = checkedShare(beats, now)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Rounded down, so a small gap never shows as 100%.
        SectionTitle(if (share == null) "Not checked yet" else "Watching ${(share * 100).toInt()}% of the time")
        Quiet(
            if (share == null) "TrueStep checks itself about every 15 minutes once counting is on."
            else "Since ${dayAndTime(beats.first())}. TrueStep checks itself about every 15 minutes. If a check is missing, steps may be missing too. A sleeping phone can also delay a check.",
        )
        gaps.forEach { Text("Possible gap: ${dayAndTime(it.startMs)} to ${dayAndTime(it.endMs)}") }
    }
    CounterComparison(total, dayStart, ::time)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle("Not proven yet")
        Quiet("TrueStep does not know how accurate these counters are on your phone. Your counted walks will show that.")
    }
    Column {
        if (running) OutlinedButton(onStop, Modifier.fillMaxWidth().heightIn(52.dp)) { Text("Stop counting") }
        TextButton(onShowSensors) { Text("Sensors in this phone") }
    }
}

private fun permissionsToAsk(): Array<String> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Manifest.permission.ACTIVITY_RECOGNITION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()
