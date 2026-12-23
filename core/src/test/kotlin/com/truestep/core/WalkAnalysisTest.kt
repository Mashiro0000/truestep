package com.truestep.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WalkAnalysisTest {
    private val minute = 60_000L

    /** Evenly timed steps. */
    private fun steps(startMs: Long, count: Int, cadence: Int) = List(count) { startMs + it * minute / cadence }

    @Test
    fun aLongPauseSplitsTwoWalksAndAShuffleIsIgnored() {
        val times = steps(0, 201, 100) + steps(10 * minute, 5, 100) + steps(20 * minute, 361, 120)
        assertEquals(listOf(Walk(0, 2 * minute, 201), Walk(20 * minute, 23 * minute, 361)), walks(times))
        assertEquals(listOf(100, 120), walks(times).map { it.cadence })
    }

    @Test
    fun aShortPauseDoesNotSplitAWalk() =
        assertEquals(1, walks(steps(0, 100, 100) + steps(minute + 15_000, 100, 100)).size)

    @Test
    fun noStepsGiveNoWalks() = assertEquals(emptyList(), walks(emptyList()))

    @Test
    fun liveCadenceNeedsRecentSteps() {
        val times = steps(0, 60, 120) // The last step is at 29.5 seconds.
        assertEquals(120, cadenceNow(times, 30_000))
        assertNull(cadenceNow(times, 40_000))
        assertNull(cadenceNow(times.take(2), 1_000))
        assertNull(cadenceNow(emptyList(), 0))
    }

    @Test
    fun checkedShareDropsWithGaps() {
        assertNull(checkedShare(emptyList(), 100))
        assertEquals(1.0, checkedShare(listOf(0, 15 * minute), 30 * minute))
        assertEquals(0.5, checkedShare(listOf(0, 15 * minute, 30 * minute, 45 * minute, 60 * minute), 120 * minute))
    }

    @Test fun `saved lumps join into walks, and long pauses split them`() {
        val s = 1_000L
        val spans = listOf(
            StepSpan(0, 20 * s, 10), StepSpan(20 * s, 80 * s, 60), // one walk
            StepSpan(80 * s, 2_300 * s, 266), // mostly standing still
            StepSpan(2_300 * s, 2_320 * s, 10), // too short to be a walk
            StepSpan(2_400 * s, 2_460 * s, 50),
        )
        assertEquals(listOf(Walk(0, 80 * s, 70), Walk(2_400 * s, 2_460 * s, 50)), walksFromSpans(spans))
    }
}
