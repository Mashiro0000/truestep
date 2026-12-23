package com.truestep.core

/** One value from the phone's step counter, which counts up from zero after each restart. */
data class StepReading(val bootCount: Int, val sensorTimeNs: Long, val counter: Long)

/**
 * Steps to add for [current]. [previous] is the newest reading saved so far.
 * When unsure it returns 0: a missed step is better than an invented one.
 */
fun newSteps(previous: StepReading?, current: StepReading): Long = when {
    // The first reading ever is only a starting point; its steps were taken before TrueStep.
    previous == null -> 0
    // After a restart the counter began at zero, so all its steps are new. A phone that kept its old
    // total would double the count, so refuse a total nobody could have walked since the restart.
    current.bootCount > previous.bootCount ->
        if (current.counter * 1_000_000_000.0 <= current.sensorTimeNs.toDouble() * Config.MAX_STEPS_PER_SECOND) current.counter else 0
    // An old reading that arrived late, already included in the newer total.
    current.bootCount < previous.bootCount || current.sensorTimeNs <= previous.sensorTimeNs -> 0
    // A drop without a restart means the sensor reset itself. Start again from the new value.
    else -> (current.counter - previous.counter).coerceAtLeast(0)
}

/** Time ranges to copy from a source, at most a day each, starting on a whole minute. [lastCopyMs] is 0 before the first copy. */
fun syncWindows(lastCopyMs: Long, nowMs: Long, historyDays: Long): List<LongRange> {
    val day = 24 * 3_600_000L
    val from = maxOf(lastCopyMs - Config.COPY_AGAIN_HOURS * 3_600_000, nowMs - historyDays * day) / 60_000 * 60_000
    return (from until nowMs step day).map { it..minOf(it + day, nowMs) }
}

data class Gap(val startMs: Long, val endMs: Long)

/** Stretches with no heartbeat. [heartbeats] are UTC times, oldest first. */
fun possibleGaps(heartbeats: List<Long>, nowMs: Long): List<Gap> =
    (heartbeats + nowMs).zipWithNext(::Gap).filter { it.endMs - it.startMs > Config.POSSIBLE_GAP_MINUTES * 60_000 }
