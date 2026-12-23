package com.truestep.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SensorReportTest {
    private fun sensor(type: Int, wakeUp: Boolean = false, power: Float = 0.5f) = SensorInfo(
        name = "Chip \"$type\" \\ µ", vendor = "Vendor", type = type, typeName = "t$type",
        resolution = 0.0023956299f, minDelayUs = 5000, powerMa = power,
        fifoMaxEvents = 4500, fifoReservedEvents = 300, wakeUp = wakeUp,
    )

    private fun report(vararg sensors: SensorInfo) =
        SensorReport(1_766_000_000_000, 330, "MAKER", "MODEL1", "15", 35, "2025-01-01", "0.1", sensors.toList())

    @Test
    fun exportReadsBackUnchanged() {
        val original = report(sensor(1), sensor(19, wakeUp = true))
        assertEquals(original, SensorReport.fromJson(original.toJson()))
    }

    @Test
    fun oddPowerValueDoesNotBreakExport() {
        val original = report(sensor(1, power = Float.NaN))
        assertTrue(SensorReport.fromJson(original.toJson()).sensors.single().powerMa.isNaN())
    }

    @Test
    fun keySensorsKeepEveryVariantAndMissingOnesAreEmpty() {
        val r = report(sensor(19), sensor(19, wakeUp = true), sensor(5))
        assertEquals(2, r.matching(KeySensor.STEP_COUNTER).size)
        assertTrue(r.matching(KeySensor.GYROSCOPE).isEmpty())
        assertEquals(listOf(5), r.others().map { it.type })
    }

    @Test
    fun minDelayCoversAllThreeMeanings() {
        assertTrue("200 readings" in describeMinDelay(5000))
        assertTrue("changes" in describeMinDelay(0))
        assertTrue("once" in describeMinDelay(-1))
    }
}
