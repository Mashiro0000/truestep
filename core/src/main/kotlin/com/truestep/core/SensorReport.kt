package com.truestep.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The sensors TrueStep cares about. [type] is Android's own number for `Sensor.TYPE_*`. */
enum class KeySensor(val type: Int, val label: String, val purpose: String) {
    ACCELEROMETER(1, "Accelerometer", "Feels movement. The only sensor TrueStep must have."),
    GYROSCOPE(4, "Gyroscope", "Feels rotation. Helpful, not required."),
    STEP_COUNTER(19, "Step counter", "The phone's own step total. Source A in our test."),
    STEP_DETECTOR(18, "Step detector", "Signals each single step."),
    SIGNIFICANT_MOTION(17, "Significant motion", "Tells a sleeping phone that you started moving."),
}

/** Values exactly as Android reports them. */
@Serializable
data class SensorInfo(
    val name: String,
    val vendor: String,
    val type: Int,
    val typeName: String,
    val resolution: Float,
    /** Microseconds. 0 = reports only on change, below 0 = reports once per request. */
    val minDelayUs: Int,
    val powerMa: Float,
    /** Most readings the chip may store while the phone sleeps. Shared with other sensors. */
    val fifoMaxEvents: Int,
    /** Readings the chip always keeps space for. */
    val fifoReservedEvents: Int,
    val wakeUp: Boolean,
)

@Serializable
data class SensorReport(
    val exportedAtUtcMs: Long,
    val zoneOffsetMinutes: Int,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdk: Int,
    val securityPatch: String,
    val appVersion: String,
    val sensors: List<SensorInfo>,
) {
    /** A phone can have several versions of one sensor, for example wake-up and normal. */
    fun matching(key: KeySensor) = sensors.filter { it.type == key.type }

    fun others() = sensors.filter { s -> KeySensor.entries.none { it.type == s.type } }

    fun toJson(): String = json.encodeToString(this)

    companion object {
        // A badly behaved phone may report NaN; the export must still work.
        private val json = Json {
            prettyPrint = true
            allowSpecialFloatingPointValues = true
        }

        fun fromJson(text: String): SensorReport = json.decodeFromString(text)
    }
}

fun describeMinDelay(us: Int): String = when {
    us > 0 -> "$us µs (up to ${1_000_000 / us} readings a second)"
    us == 0 -> "0 (reports only when the value changes)"
    else -> "$us (reports once, then switches off)"
}

fun describeFifo(sensor: SensorInfo): String =
    if (sensor.fifoMaxEvents == 0) "0 (cannot store readings while the phone sleeps)"
    else "up to ${sensor.fifoMaxEvents} readings, ${sensor.fifoReservedEvents} guaranteed"
