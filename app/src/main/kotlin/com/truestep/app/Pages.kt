package com.truestep.app

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.truestep.core.Config
import com.truestep.core.Gap
import com.truestep.core.Walk
import com.truestep.core.averageChange
import com.truestep.core.partOf
import com.truestep.core.stepsByPart
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import kotlin.math.abs
import kotlin.math.roundToInt

/** Enough for this month and the whole month before it. */
// shortcut: older days stay saved but cannot be opened, add paging in Stage 1.
const val DAYS_SHOWN = 62

/** Everything the Home and Activity pages show. */
data class Activity(
    val nowMs: Long,
    val today: LocalDate,
    /** [DAYS_SHOWN] days, today last, each in 96 quarters of an hour. Null means nobody knows. */
    val days: List<List<Long?>>,
    /** The first moment we know anything about. */
    val knownSinceMs: Long?,
    /** When TrueStep began. Steps before it come from the history the phone saved. */
    val countingSinceMs: Long?,
    val stepTimes: List<Long>,
    val walks: List<Walk>,
    val gaps: List<Gap>,
    val counting: Boolean,
) {
    val steps get() = days.last().sumOf { it ?: 0 }
    fun quarters(date: LocalDate): List<Long?> = days.getOrNull(days.lastIndex - (today.toEpochDay() - date.toEpochDay()).toInt()) ?: List(96) { null }
    fun total(date: LocalDate): Long? = quarters(date).filterNotNull().takeIf { it.isNotEmpty() }?.sum()
    fun isFromPhone(ms: Long) = countingSinceMs == null || ms < countingSinceMs
    /** Earlier days that are known from midnight to midnight. */
    val fullDays get() = (DAYS_SHOWN - 1L downTo 1).map(today::minusDays).filter { knownSinceMs != null && startOf(it) >= knownSinceMs && total(it) != null }
}

fun startOf(date: LocalDate) = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun number(value: Long) = NumberFormat.getIntegerInstance().format(value)

/** The clock time at which a quarter begins: 26 is 6:30 am. */
fun clockTime(quarter: Int): String {
    val hour = quarter / 4 % 24
    val minutes = if (quarter % 4 == 0) "" else ":${quarter % 4 * 15}"
    return "${(hour + 11) % 12 + 1}$minutes ${if (hour < 12) "am" else "pm"}"
}

private fun say(date: LocalDate, pattern: String) = date.format(DateTimeFormatter.ofPattern(pattern))

fun minutes(value: Double) = value.roundToInt().let { if (it >= 60) "${it / 60} h ${it % 60} min" else "$it min" }

@Composable
fun Pages(activity: Activity, onStart: () -> Unit, notice: @Composable () -> Unit, startPage: Int = 0, startView: Int = 0, walksOn: @Composable (LocalDate) -> List<Walk>, proof: @Composable () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(startPage) }
    BackHandler(page != 0) { page = 0 }
    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf("Today" to R.drawable.ic_road, "Activity" to R.drawable.ic_steps, "Proof" to R.drawable.ic_check).forEachIndexed { i, (name, icon) ->
                    NavigationBarItem(page == i, { page = i }, { Icon(painterResource(icon), null) }, label = { Text(name) })
                }
            }
        },
    ) { insets ->
        // Only the bottom inset: the page headings run up behind the status bar.
        Column(Modifier.fillMaxSize().padding(bottom = insets.calculateBottomPadding())) {
            when (page) {
                0 -> HomePage(activity, onStart, onOpenActivity = { page = 1 }, notice)
                1 -> ActivityPage(activity, startView, walksOn)
                else -> proof()
            }
        }
    }
}

/** Dark, so the white status bar icons are readable in light mode too. */
@Composable
fun PageHeading(title: String) = Text(
    title,
    Modifier.fillMaxWidth().background(Asphalt).statusBarsPadding().padding(20.dp, 28.dp, 20.dp, 16.dp).semantics { heading() },
    color = RoadLine,
    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = RoadLettering, fontWeight = FontWeight.Bold),
)

@Composable
fun HeadedPage(title: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    PageHeading(title)
    Column(Modifier.padding(16.dp, 20.dp), Arrangement.spacedBy(20.dp), content = content)
}

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontFamily = RoadLettering, fontWeight = FontWeight.Bold))

@Composable
fun Quiet(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Fact(value: String, meaning: String) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
    Text(
        value, Modifier.weight(0.4f).alignByBaseline(),
        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = RoadLettering, fontWeight = FontWeight.Bold),
    )
    Text(meaning, Modifier.weight(0.6f).alignByBaseline(), style = MaterialTheme.typography.bodyLarge)
}

/** One day in 15-minute bars. */
@Composable
private fun DayChart(activity: Activity, date: LocalDate) {
    val start = startOf(date)
    StepChart(
        activity.quarters(date),
        ticks = (0..24 step 4).map { it * 4f to clockTime(it * 4).replace(' ', '\n') },
        colorOf = { if (activity.isFromPhone(start + it * 900_000L)) RoadLine else RoadPaint },
        whenText = { "at ${clockTime(it)}" },
        gaps = activity.gaps.map { (it.startMs - start) / 900_000f..(it.endMs - start) / 900_000f }.filter { it.endInclusive > 0 && it.start < 96 },
        until = ((activity.nowMs - start) / 900_000 + 1).coerceIn(1, 96).toInt(),
    )
}

@Composable
private fun ChartNotes(activity: Activity, dates: List<LocalDate>, how: String = "Tap a bar, or slide your finger across.") {
    val from = startOf(dates.first())
    val until = startOf(dates.last().plusDays(1))
    val phone = dates.any { activity.isFromPhone(startOf(it)) && activity.total(it) != null }
    Quiet(
        listOfNotNull(
            how,
            "White comes from the step history this phone saved before TrueStep started. Yellow is counted by TrueStep.".takeIf { phone },
            "Striped areas are times when steps may be missing.".takeIf { dates.size == 1 && activity.gaps.any { it.endMs > from && it.startMs < until } },
        ).joinToString(" "),
    )
}

/** Shown instead of an empty chart, which would look like zero steps. [last] is the last day of the period. */
private fun whyNotKnown(activity: Activity, last: LocalDate): String {
    val since = activity.knownSinceMs ?: return "Nothing is saved yet. Your steps will show here once counting is on and you start walking."
    return when {
        startOf(last.plusDays(1)) <= since -> "Steps are known from ${say(Instant.ofEpochMilli(since).atZone(ZoneId.systemDefault()).toLocalDate(), "d MMMM yyyy")} on. This is earlier, so there is nothing to show."
        last <= activity.today.minusDays(DAYS_SHOWN.toLong()) -> "This is too long ago to show here. Any steps saved then are still kept."
        else -> "TrueStep's checks are missing for this time, so nobody knows how many steps there were. That is not the same as zero."
    }
}

@Composable
private fun Walks(activity: Activity, walks: List<Walk>) {
    val context = LocalContext.current
    if (walks.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Walks")
        walks.asReversed().forEach { walk ->
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Quiet(DateUtils.formatDateTime(context, walk.startMs, DateUtils.FORMAT_SHOW_TIME))
                    val part = partOf(Instant.ofEpochMilli(walk.startMs).atZone(ZoneId.systemDefault()).hour)
                    Text("${part.name.lowercase().replaceFirstChar(Char::uppercase)} walk", style = MaterialTheme.typography.titleMedium)
                    Text("${minutes(walk.minutes.coerceAtLeast(1.0))}, ${number(walk.steps.toLong())} steps", style = MaterialTheme.typography.bodyMedium)
                }
                if (!activity.isFromPhone(walk.startMs)) Text(if (walk.cadence >= Config.BRISK_STEPS_A_MINUTE) "Fast pace" else "Easy pace", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (walks.any { !activity.isFromPhone(it.startMs) }) Quiet("Fast pace means ${Config.BRISK_STEPS_A_MINUTE} steps a minute or more. For most adults that is moderate exercise.")
    }
}

@Composable
private fun ActivityPage(activity: Activity, startView: Int, walksOn: @Composable (LocalDate) -> List<Walk>) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    var view by rememberSaveable { mutableIntStateOf(startView) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    // How far back the calendar was when a day was opened from it, so the phone's Back button returns there.
    var calendarBack by rememberSaveable { mutableStateOf<Int?>(null) }
    BackHandler(calendarBack != null) {
        view = 2
        back = calendarBack ?: 0
        calendarBack = null
    }
    val today = activity.today
    PageHeading("My activity")
    PrimaryTabRow(
        view, containerColor = Asphalt, contentColor = RoadLine,
        indicator = { TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(view), color = RoadPaint) },
    ) {
        listOf("Day", "Week", "Month").forEachIndexed { i, name -> Tab(view == i, { view = i; back = 0; calendarBack = null }, text = { Text(name) }) }
    }
    val firstDayOfWeek = WeekFields.of(LocalConfiguration.current.locales[0]).firstDayOfWeek
    val first = when (view) {
        0 -> today.minusDays(back.toLong())
        1 -> today.minusWeeks(back.toLong()).with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        else -> today.minusMonths(back.toLong()).withDayOfMonth(1)
    }
    val dates = List(if (view == 0) 1 else if (view == 1) 7 else first.lengthOfMonth()) { first.plusDays(it.toLong()) }
    val totals = dates.map(activity::total)
    fun colorOf(date: LocalDate) = if (activity.isFromPhone(startOf(date))) RoadLine else RoadPaint

    Column(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(20.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val earlier = activity.knownSinceMs != null && startOf(first) > activity.knownSinceMs && first > today.minusDays(DAYS_SHOWN - 1L)
            IconButton({ back++ }, enabled = earlier) { Icon(painterResource(R.drawable.ic_earlier), "Earlier") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    when {
                        view == 2 -> say(first, "MMMM yyyy")
                        view == 1 -> "${say(first, if (first.month == dates.last().month) "d" else "d MMM")} to ${say(dates.last(), "d MMMM")}"
                        back == 0 -> "Today"
                        back == 1 -> "Yesterday"
                        else -> say(first, "EEEE, d MMMM")
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    if (totals.all { it == null }) "Not known" else "${number(totals.sumOf { it ?: 0 })} steps",
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = RoadLettering, fontWeight = FontWeight.Bold),
                )
            }
            IconButton({ back-- }, enabled = back > 0) { Icon(painterResource(R.drawable.ic_earlier), "Later", Modifier.rotate(180f)) }
        }
        val unknown = totals.all { it == null }
        if (unknown) RoadPanel { Text(whyNotKnown(activity, dates.last()), color = RoadLine, style = MaterialTheme.typography.bodyLarge) }
        // A new period starts with its own bubble.
        else key(view, back) {
            RoadPanel {
                when (view) {
                    0 -> DayChart(activity, first)
                    1 -> StepChart(
                        totals,
                        ticks = dates.mapIndexed { i, date -> i + 0.5f to say(date, "EEE") },
                        colorOf = { colorOf(dates[it]) },
                        whenText = { "on ${say(dates[it], "EEE d MMM")}" },
                        until = dates.count { it <= today },
                        goal = Config.DAILY_GOAL,
                        boldTick = dates.indexOf(today),
                    )
                    else -> MonthCalendar(dates, today, firstDayOfWeek, activity::total, ::colorOf) {
                        calendarBack = back
                        view = 0
                        back = (today.toEpochDay() - it.toEpochDay()).toInt()
                    }
                }
            }
        }
        if (!unknown) {
            if (view == 2) ChartNotes(activity, dates, "A bigger circle means more steps. Tap a day to open it.") else ChartNotes(activity, dates)
        }
        if (view > 0) {
            val full = activity.fullDays.filter { it in dates }
            if (full.size > 1) {
                val best = full.maxBy { activity.total(it) ?: 0 }
                Fact(number(full.sumOf { activity.total(it) ?: 0 } / full.size), "steps on an average day")
                val before = if (view == 1) first.minusWeeks(1) else first.minusMonths(1)
                fun totalsOf(days: List<LocalDate>) = days.mapNotNull(activity::total)
                val known = activity.fullDays.filter { it >= before && it < first }
                averageChange(totalsOf(full), totalsOf(known))?.let { change ->
                    val part = if (before.plusDays(known.size.toLong()) < first) " (${known.size} days known)" else ""
                    val than = (if (view == 1) "the week before" else "in ${say(before, "MMMM")}") + part
                    if (change == 0L) Fact("The same", "on an average day as $than")
                    else Fact("${number(abs(change))} ${if (change > 0) "more" else "fewer"}", "on an average day than $than")
                }
                Fact(say(best, "EEE d MMM"), "was your best day, with ${number(activity.total(best) ?: 0)} steps")
            }
            if (full.isNotEmpty()) {
                Fact("${dates.count { (activity.total(it) ?: 0) >= Config.DAILY_GOAL }}", "days with ${number(Config.DAILY_GOAL)} steps or more")
            }
        }
        val parts = stepsByPart(dates.map(activity::quarters))
        val most = parts.values.max()
        if (most > 0) {
            SectionTitle("Time of day")
            RoadPanel { parts.forEach { (part, steps) -> AmountRow(part.label, steps, most) } }
        }
        if (view == 0) Walks(activity, walksOn(first))
    }
}
