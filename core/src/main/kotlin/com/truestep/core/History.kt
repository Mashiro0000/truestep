package com.truestep.core

/**
 * Steps for each quarter of an hour, 96 in a day. Null means nobody knows: the quarter is in the future, was before
 * the first record at [knownSinceMs], or touches a gap. Zero means there were no steps.
 */
fun quartersOfDay(steps: Map<Int, Long>, dayStartMs: Long, knownSinceMs: Long, nowMs: Long, gaps: List<Gap>): List<Long?> = List(96) { quarter ->
    val start = dayStartMs + quarter * 900_000L
    val end = start + 900_000L
    steps[quarter] ?: if (start > nowMs || end <= knownSinceMs || gaps.any { it.startMs < end && it.endMs > start }) null else 0
}

enum class DayPart(val label: String) {
    MORNING("Morning, 5 am to 12 pm"), AFTERNOON("Afternoon, 12 to 5 pm"), EVENING("Evening, 5 to 9 pm"), NIGHT("Night, 9 pm to 5 am")
}

/** Steps of all [days] together, by part of the day. Each day is a list from [quartersOfDay]. */
fun stepsByPart(days: List<List<Long?>>): Map<DayPart, Long> = DayPart.entries.associateWith { part ->
    days.sumOf { day -> day.withIndex().sumOf { (quarter, steps) -> if (partOf(quarter / 4) == part) steps ?: 0 else 0 } }
}

fun partOf(hour: Int) = when (hour) {
    in 5..11 -> DayPart.MORNING
    in 12..16 -> DayPart.AFTERNOON
    in 17..20 -> DayPart.EVENING
    else -> DayPart.NIGHT
}

/** The middle value of the steps taken before [quarter] on earlier days, or null when there are too few days to call it usual. */
fun usualStepsBefore(quarter: Int, earlierDays: List<List<Long?>>): Long? {
    if (earlierDays.size < Config.MIN_USUAL_DAYS) return null
    val totals = earlierDays.map { day -> day.take(quarter).sumOf { it ?: 0 } }.sorted()
    return (totals[(totals.size - 1) / 2] + totals[totals.size / 2]) / 2
}

/** How far the average day moved from [before] to [now], or null when either has too few days to compare. */
fun averageChange(now: List<Long>, before: List<Long>): Long? =
    if (minOf(now.size, before.size) < Config.MIN_USUAL_DAYS) null else now.sum() / now.size - before.sum() / before.size
