package com.truestep.core

import kotlin.test.Test
import kotlin.test.assertEquals

class StepMathTest {
    private fun reading(boot: Int, seconds: Long, counter: Long) = StepReading(boot, seconds * 1_000_000_000, counter)

    /** Feeds readings the way the app does: the newest one by boot and sensor time is the baseline. */
    private fun total(vararg readings: StepReading): Long {
        var newest: StepReading? = null
        return readings.sumOf { r ->
            newSteps(newest, r).also {
                newest = listOfNotNull(newest, r).maxWith(compareBy({ it.bootCount }, { it.sensorTimeNs }))
            }
        }
    }

    @Test
    fun firstReadingIsOnlyAStartingPoint() = assertEquals(0, total(reading(1, 9000, 5000)))

    @Test
    fun normalWalkAddsTheDifference() =
        assertEquals(30, total(reading(1, 100, 5000), reading(1, 110, 5012), reading(1, 120, 5030)))

    @Test
    fun restartKeepsOldStepsAndAddsNewOnes() =
        assertEquals(125, total(reading(1, 100, 5000), reading(1, 200, 5100), reading(2, 60, 0), reading(2, 90, 25)))

    @Test
    fun stepsTakenBeforeTheServiceStartsAfterARestartCount() =
        assertEquals(20, total(reading(1, 100, 5000), reading(2, 60, 20)))

    @Test
    fun phoneThatKeepsItsTotalAfterARestartIsNotCountedTwice() =
        assertEquals(10, total(reading(1, 100, 5000), reading(2, 60, 5000), reading(2, 70, 5010)))

    @Test
    fun repeatedAndLateReadingsAddNothing() =
        assertEquals(
            20,
            total(reading(1, 100, 5000), reading(1, 110, 5010), reading(1, 110, 5010), reading(1, 105, 5005), reading(1, 120, 5020)),
        )

    @Test
    fun sensorResetNeverGoesNegative() =
        assertEquals(15, total(reading(1, 100, 5000), reading(1, 110, 5010), reading(1, 120, 3), reading(1, 130, 8)))

    @Test
    fun missingHeartbeatsBecomePossibleGaps() {
        val m = 60_000L
        assertEquals(emptyList(), possibleGaps(listOf(0, 15 * m, 32 * m), 60 * m))
        assertEquals(listOf(Gap(15 * m, 90 * m)), possibleGaps(listOf(0, 15 * m, 90 * m), 100 * m))
        assertEquals(listOf(Gap(0, 120 * m)), possibleGaps(listOf(0), 120 * m))
        assertEquals(emptyList(), possibleGaps(emptyList(), 100 * m))
    }

    @Test
    fun copyWindowsCoverEverythingWithoutHoles() {
        val hour = 3_600_000L
        val now = 1_798_000_000_123L
        val first = syncWindows(0, now, Config.COPY_DAYS)
        assertEquals((now - 240 * hour) / 60_000 * 60_000, first.first().first)
        first.zipWithNext { a, b -> assertEquals(a.last, b.first) }
        assertEquals(now, first.last().last)
        // Later copies go back one more day, for steps that were reported late.
        assertEquals((now - 27 * hour) / 60_000 * 60_000, syncWindows(now - 3 * hour, now, Config.COPY_DAYS).first().first)
    }
}
