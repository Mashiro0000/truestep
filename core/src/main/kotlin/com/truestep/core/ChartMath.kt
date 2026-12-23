package com.truestep.core

import kotlin.math.abs

/** A round number at or above [most] for the top line of a chart. Half of it is round too. */
fun chartTop(most: Long): Long {
    var unit = 10L
    while (true) {
        listOf(1, 2, 4, 6, 8).firstOrNull { it * unit >= most }?.let { return it * unit }
        unit *= 10
    }
}

/** The bar a finger meant: the closest one with steps within [reach] bars, or [touched] itself when there is none. */
fun nearestWithSteps(values: List<Long?>, touched: Int, reach: Int): Int =
    values.indices.filter { abs(it - touched) <= reach && (values[it] ?: 0) > 0 }.minByOrNull { abs(it - touched) } ?: touched
