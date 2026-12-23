package com.truestep.core

import kotlin.math.roundToInt

/** One stretch of walking without a long pause. [cadence] is in steps a minute. */
data class Walk(val startMs: Long, val endMs: Long, val steps: Int) {
    val minutes: Double get() = (endMs - startMs) / 60_000.0
    val cadence: Int get() = ((steps - 1) / minutes).roundToInt()
}

/** Splits single steps into walks. [stepTimes] are UTC times, oldest first. Short shuffles are left out. */
fun walks(stepTimes: List<Long>): List<Walk> {
    val found = mutableListOf<Walk>()
    var first = 0
    for (i in stepTimes.indices) {
        val ends = i == stepTimes.lastIndex || stepTimes[i + 1] - stepTimes[i] > Config.WALK_BREAK_SECONDS * 1000
        if (!ends) continue
        val steps = i - first + 1
        if (steps >= Config.MIN_WALK_STEPS && stepTimes[i] > stepTimes[first]) found += Walk(stepTimes[first], stepTimes[i], steps)
        first = i + 1
    }
    return found
}

/** Steps saved by the phone as one lump between two times. */
data class StepSpan(val startMs: Long, val endMs: Long, val steps: Int)

/** Joins lumps of steps into walks, oldest first. The times are rough, so do not read a pace from them. */
fun walksFromSpans(spans: List<StepSpan>): List<Walk> {
    val found = mutableListOf<Walk>()
    for (span in spans) {
        val length = span.endMs - span.startMs
        if (length > Config.WALK_BREAK_SECONDS * 1000 && span.steps * 60_000L < length * Config.PAUSED_STEPS_A_MINUTE) continue
        val last = found.lastOrNull()
        if (last != null && span.startMs - last.endMs <= Config.WALK_BREAK_SECONDS * 1000) {
            found[found.lastIndex] = Walk(last.startMs, maxOf(last.endMs, span.endMs), last.steps + span.steps)
        } else found += Walk(span.startMs, span.endMs, span.steps)
    }
    return found.filter { it.steps >= Config.MIN_WALK_STEPS }
}

/** Steps a minute right now, or null when the person is not clearly walking. */
fun cadenceNow(stepTimes: List<Long>, nowMs: Long): Int? {
    val recent = stepTimes.takeLast(10).filter { nowMs - it < 12_000 }
    if (recent.size < 4 || nowMs - recent.last() > 3_000 || recent.last() == recent.first()) return null
    return ((recent.size - 1) * 60_000.0 / (recent.last() - recent.first())).roundToInt()
}

/** Share of the time, 0 to 1, in which TrueStep's own checks arrived. Null before the first check. */
fun checkedShare(heartbeats: List<Long>, nowMs: Long): Double? {
    val total = nowMs - (heartbeats.firstOrNull() ?: return null)
    if (total <= 0) return 1.0
    return 1 - possibleGaps(heartbeats, nowMs).sumOf { it.endMs - it.startMs }.toDouble() / total
}
