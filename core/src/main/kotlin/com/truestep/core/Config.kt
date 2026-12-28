package com.truestep.core

/** Every threshold lives here, with where it came from. */
object Config {
    /** Starting value, not measured: sprinters take about 5 steps a second. Used only as a sanity limit after a restart. */
    const val MAX_STEPS_PER_SECOND = 5

    /** Our choice. Also the shortest repeat WorkManager allows. */
    const val HEARTBEAT_MINUTES = 15L

    /** Starting value: two heartbeats plus 5 minutes, because Android may run one late. */
    const val POSSIBLE_GAP_MINUTES = 35L

    /** Our choice: every few hours is enough for a comparison. */
    const val COPY_EVERY_HOURS = 3L

    /** The Recording API keeps up to 10 days (official docs, 2026-01-19). */
    const val COPY_DAYS = 10L

    /** Health Connect gives apps 30 days from before the permission. One less, because asking for more is an error. */
    const val PHONE_HISTORY_DAYS = 29L

    /** Starting value: sources B and C may report late, so each copy reads the last day again. */
    const val COPY_AGAIN_HOURS = 24L

    /** Starting value: a pause longer than this ends a walk, so a road crossing does not. */
    const val WALK_BREAK_SECONDS = 60L

    /** Starting value: a longer record slower than this hides a pause, so it is not part of a walk. */
    const val PAUSED_STEPS_A_MINUTE = 20

    /** Starting value: fewer steps than this is moving about, not a walk. */
    const val MIN_WALK_STEPS = 40

    /** About 100 steps a minute is moderate effort for adults: Tudor-Locke and others, Br J Sports Med, 2018. */
    const val BRISK_STEPS_A_MINUTE = 100

    /** Starting value: a sleeping phone may hold step times this long before handing them over. */
    const val STEP_TIME_DELAY_MINUTES = 5L

    /** Our choice: with fewer earlier days, one odd day would decide what "usual" or "average" means. */
    const val MIN_USUAL_DAYS = 3

    /** Our choice: one week, so each weekday counts once. */
    const val USUAL_DAYS = 7

    /** A common daily goal. */
    // shortcut: the same for everyone, make it a setting before other people use the app.
    const val DAILY_GOAL = 10_000L
}
