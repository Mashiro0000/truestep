package com.truestep.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ChartMathTest {
    @Test fun `top line is round and never below the tallest bar`() {
        assertEquals(10, chartTop(0))
        assertEquals(800, chartTop(720))
        assertEquals(800, chartTop(800))
        assertEquals(1_000, chartTop(801))
        assertEquals(20_000, chartTop(10_001))
    }

    @Test fun `a finger finds the closest bar with steps`() {
        val values = listOf(null, 0L, 5L, 0L, 0L, 0L, 9L)
        assertEquals(2, nearestWithSteps(values, 3, 2))
        assertEquals(6, nearestWithSteps(values, 5, 3))
        assertEquals(6, nearestWithSteps(values, 6, 3))
        assertEquals(4, nearestWithSteps(values, 4, 1))
    }
}
