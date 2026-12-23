package com.truestep.app

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.truestep.core.StepReading
import com.truestep.core.StepSpan
import com.truestep.core.newSteps
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow

/** Source A: one raw value from the step counter, plus the steps it added. Never deleted. */
@Entity(indices = [Index("wallMs"), Index("bootCount", "sensorTimeNs")])
data class CounterReading(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sensorTimeNs: Long,
    /** When the phone handed us the value, UTC. */
    val wallMs: Long,
    val zoneOffsetMinutes: Int,
    val bootCount: Int,
    val counter: Long,
    // shortcut: steps taken while the phone gave no readings all land on the day they arrive,
    // split them at midnight in Stage 1 when daily history matters.
    val newSteps: Long,
)

@Entity(indices = [Index("wallMs")])
data class Heartbeat(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wallMs: Long,
    val zoneOffsetMinutes: Int,
    val bootCount: Int,
    /** False: the phone ran our check, but the step service was not alive. */
    val counting: Boolean,
)

/** The moment of one step, from the step detector. Used for rhythm and walks, never as a fourth total. */
// shortcut: one row a step, about 3 million rows a year; pack them by minute in Stage 1.
@Entity(primaryKeys = ["bootCount", "sensorTimeNs"], indices = [Index("wallMs")])
data class StepMoment(val bootCount: Int, val sensorTimeNs: Long, val wallMs: Long)

/** Steps copied from source B or C. The key stops the same steps being saved twice. */
@Entity(primaryKeys = ["source", "sourceKey"], indices = [Index("startMs")])
data class CopiedSteps(
    val source: String,
    val sourceKey: String,
    val startMs: Long,
    val endMs: Long,
    val zoneOffsetMinutes: Int,
    val steps: Long,
    val copiedMs: Long,
)

data class SourceTotal(val source: String, val steps: Long, val lastMs: Long)

/** Steps in 15 minutes. [quarter] is 0 to 95. [day] counts days since 1970, like LocalDate.toEpochDay. */
data class QuarterSteps(val day: Long, val quarter: Int, val steps: Long)

data class DayTotal(val steps: Long, val lastMs: Long?)

@Dao
abstract class StepDao {
    @Insert
    protected abstract fun insert(reading: CounterReading)

    @Query("SELECT bootCount, sensorTimeNs, counter FROM CounterReading ORDER BY bootCount DESC, sensorTimeNs DESC LIMIT 1")
    protected abstract fun newest(): StepReading?

    @Transaction
    open fun save(reading: StepReading, wallMs: Long) = insert(
        CounterReading(
            sensorTimeNs = reading.sensorTimeNs,
            wallMs = wallMs,
            zoneOffsetMinutes = zoneOffsetMinutes(wallMs),
            bootCount = reading.bootCount,
            counter = reading.counter,
            newSteps = newSteps(newest(), reading),
        ),
    )

    @Insert
    abstract fun insert(heartbeat: Heartbeat)

    @Query(
        "SELECT COALESCE(SUM(newSteps), 0) AS steps, " +
            "(SELECT MAX(wallMs) FROM CounterReading) AS lastMs FROM CounterReading WHERE wallMs >= :dayStartMs",
    )
    abstract fun totalSince(dayStartMs: Long): Flow<DayTotal>

    @Query("SELECT MIN(wallMs) FROM CounterReading")
    abstract fun countingSince(): Flow<Long?>

    /** The first moment we know anything about, from TrueStep or from the history the phone saved. */
    @Query(
        "SELECT MIN(t) FROM (SELECT MIN(wallMs) AS t FROM CounterReading " +
            "UNION ALL SELECT MIN(startMs) FROM CopiedSteps WHERE source = :history)",
    )
    abstract fun knownSince(history: String): Flow<Long?>

    /**
     * One source for each period, never two: the phone's history up to TrueStep's first reading, TrueStep after it.
     * A record that touches that moment is left out, because missing a few steps is better than counting them twice.
     */
    // shortcut: a record that crosses into the next 15 minutes counts where it began, and all rows are added up again
    // after each step while the app is open. Save finished days as totals in Stage 1.
    @Query(
        "SELECT t / 96 AS day, t % 96 AS quarter, SUM(steps) AS steps FROM (" +
            "SELECT (wallMs + zoneOffsetMinutes * 60000) / 900000 AS t, newSteps AS steps FROM CounterReading WHERE wallMs >= :sinceMs " +
            "UNION ALL SELECT (startMs + zoneOffsetMinutes * 60000) / 900000, steps FROM CopiedSteps " +
            "WHERE source = :history AND startMs >= :sinceMs AND endMs <= COALESCE((SELECT MIN(wallMs) FROM CounterReading), endMs)" +
            ") GROUP BY t",
    )
    abstract fun quartersSince(history: String, sinceMs: Long): Flow<List<QuarterSteps>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insert(moment: StepMoment)

    @Query("SELECT wallMs FROM StepMoment WHERE wallMs >= :fromMs AND wallMs < :untilMs ORDER BY wallMs")
    abstract fun stepTimes(fromMs: Long, untilMs: Long): Flow<List<Long>>

    /** The phone's history before TrueStep's first reading, like in [quartersSince]. */
    @Query(
        "SELECT startMs, endMs, steps FROM CopiedSteps WHERE source = :history AND startMs >= :fromMs AND startMs < :untilMs " +
            "AND endMs <= COALESCE((SELECT MIN(wallMs) FROM CounterReading), endMs) ORDER BY startMs",
    )
    abstract fun historySpans(history: String, fromMs: Long, untilMs: Long): Flow<List<StepSpan>>

    /** A source may correct its own number later, so the newest copy wins. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract fun save(steps: List<CopiedSteps>)

    /** One total for each source. They must never be added together. */
    @Query("SELECT source, SUM(steps) AS steps, MAX(endMs) AS lastMs FROM CopiedSteps WHERE startMs >= :dayStartMs GROUP BY source")
    abstract fun copiedSince(dayStartMs: Long): Flow<List<SourceTotal>>

    /** Good heartbeats since [sinceMs], plus the last one before it so a gap across the edge still shows. */
    @Query(
        "SELECT wallMs FROM Heartbeat WHERE counting AND wallMs >= COALESCE(" +
            "(SELECT MAX(wallMs) FROM Heartbeat WHERE counting AND wallMs < :sinceMs), :sinceMs) ORDER BY wallMs",
    )
    abstract fun heartbeatsSince(sinceMs: Long): Flow<List<Long>>
}

fun zoneOffsetMinutes(wallMs: Long): Int = TimeZone.getDefault().getOffset(wallMs) / 60_000

@Database(
    entities = [CounterReading::class, Heartbeat::class, CopiedSteps::class, StepMoment::class],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class StepDatabase : RoomDatabase() {
    abstract fun dao(): StepDao

    companion object {
        @Volatile private var instance: StepDatabase? = null

        fun dao(context: Context): StepDao = (instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, StepDatabase::class.java, "steps.db")
                .build().also { instance = it }
        }).dao()
    }
}
