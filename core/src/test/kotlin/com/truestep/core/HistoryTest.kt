package com.truestep.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryTest {
    private val hour = 3_600_000L

    @Test fun `unknown quarters are not zero`() {
        val day = quartersOfDay(mapOf(36 to 500L), 0, 8 * hour + 1, 13 * hour + 5, listOf(Gap(11 * hour, 11 * hour + 1)))
        assertEquals(96, day.size)
        assertNull(day[31]) // before counting began
        assertEquals(0, day[32])
        assertEquals(500, day[36]) // 9:00 to 9:15
        assertEquals(0, day[37])
        assertNull(day[44]) // gap
        assertEquals(0, day[45])
        assertEquals(0, day[52])
        assertNull(day[53]) // future
    }

    @Test fun `real steps inside a gap are kept`() =
        assertEquals(20, quartersOfDay(mapOf(3 to 20L), 0, 0, 24 * hour, listOf(Gap(0, 24 * hour)))[3])

    @Test fun `every quarter belongs to one part of the day`() {
        val parts = stepsByPart(listOf(List(96) { 1L }, List(96) { null }))
        assertEquals(mapOf(DayPart.MORNING to 28L, DayPart.AFTERNOON to 20L, DayPart.EVENING to 16L, DayPart.NIGHT to 32L), parts)
        assertEquals(7, stepsByPart(listOf(List(96) { if (it == 68) 7L else 0L }))[DayPart.EVENING]) // 5 pm
    }

    @Test fun `usual steps are the middle day and need three days`() {
        fun day(early: Long) = List(96) { if (it == 6) early else if (it == 20) 9_000L else null }
        assertNull(usualStepsBefore(12, listOf(day(100), day(200))))
        assertEquals(200, usualStepsBefore(12, listOf(day(9_999), day(100), day(200))))
        assertEquals(250, usualStepsBefore(12, listOf(day(100), day(300), day(200), day(400))))
        assertEquals(0, usualStepsBefore(6, listOf(day(1), day(2), day(3))))
    }

    @Test fun `average days are compared only with three days on both sides`() {
        assertEquals(100, averageChange(listOf(200, 300, 400), listOf(100, 200, 300, 200)))
        assertEquals(-200, averageChange(listOf(0, 0, 0), listOf(100, 200, 300)))
        assertNull(averageChange(listOf(200, 300), listOf(100, 200, 300)))
        assertNull(averageChange(listOf(200, 300, 400), emptyList()))
    }
}
