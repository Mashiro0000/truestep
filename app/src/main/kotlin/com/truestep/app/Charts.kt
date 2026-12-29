package com.truestep.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.truestep.core.chartTop
import com.truestep.core.nearestWithSteps
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Every chart sits on asphalt, so the yellow paint is easy to see in light and dark mode. */
@Composable
fun RoadPanel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(Asphalt, RoundedCornerShape(20.dp)).padding(16.dp),
    Arrangement.spacedBy(12.dp),
    content = content,
)

/** Hazard lines: time in which steps may be missing. */
private fun DrawScope.hazard(area: Rect) = clipRect(area.left, area.top, area.right, area.bottom) {
    var x = area.left - area.height
    while (x < area.right) {
        drawLine(RoadGrey.copy(alpha = 0.4f), Offset(x, area.bottom), Offset(x + area.height, area.top), 1.5.dp.toPx())
        x += 8.dp.toPx()
    }
}

/**
 * Bars with a scale and a bubble. Tap or slide to move the bubble. A null value means nobody knows, which is not zero.
 * [ticks] are labels and [gaps] are ranges, both measured in bars from the left. [whenText] completes "209 steps ...".
 * Bars from [until] on are in the future. [boldTick] is the label for today.
 */
@Composable
fun StepChart(
    values: List<Long?>, ticks: List<Pair<Float, String>>, colorOf: (Int) -> Color, whenText: (Int) -> String,
    gaps: List<ClosedFloatingPointRange<Float>> = emptyList(), until: Int = values.size, goal: Long? = null, boldTick: Int? = null,
) {
    val number = NumberFormat.getIntegerInstance()
    val most = values.maxOf { it ?: 0 }
    val top = chartTop(maxOf(most, goal ?: 0))
    var picked by remember { mutableStateOf<Int?>(null) }
    val shown = picked ?: if (most > 0) values.indexOf(most) else null
    val none = if (until < values.size) "No steps yet" else "No steps"
    val bubble = shown?.let { "${values[it]?.let { steps -> if (steps == 1L) "1 step" else "${number.format(steps)} steps" } ?: "Not known"} ${whenText(it)}" }

    val pen = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelMedium.copy(color = RoadGrey, textAlign = TextAlign.Center)
    val scale = listOf(top, top / 2).map { pen.measure(number.format(it), small) }
    val goalText = goal?.let { pen.measure(number.format(it), small.copy(color = RoadPaint)) }
    val latest by rememberUpdatedState(values.take(until))
    val scaleWidth = (scale + listOfNotNull(goalText)).maxOf { it.size.width }
    val bubbleText = pen.measure(bubble ?: none, MaterialTheme.typography.titleSmall.copy(color = Asphalt))
    val tickTexts = ticks.mapIndexed { i, (at, text) ->
        at to pen.measure(text, if (i == boldTick) small.copy(color = RoadLine, fontWeight = FontWeight.Black) else small)
    }

    Canvas(
        Modifier.fillMaxWidth().height(270.dp)
            .semantics {
                contentDescription = "Step chart"
                stateDescription = bubble ?: none
                // Lets a screen reader move from bar to bar with its volume or swipe controls.
                progressBarRangeInfo = ProgressBarRangeInfo((shown ?: 0).toFloat(), 0f..(until - 1).coerceAtLeast(1).toFloat(), (until - 2).coerceAtLeast(0))
                setProgress { picked = it.roundToInt().coerceIn(0, until - 1); true }
            }
            .pointerInput(values.size, scaleWidth) {
                fun pick(x: Float) {
                    val slot = (size.width - scaleWidth - 8.dp.toPx()) / values.size
                    picked = nearestWithSteps(latest, (x / slot).toInt().coerceIn(latest.indices), (14.dp.toPx() / slot).toInt())
                }
                // Two loops: a finger that slides sideways moves the bubble, one that slides up still scrolls the page.
                coroutineScope {
                    launch { detectTapGestures { pick(it.x) } }
                    launch { detectHorizontalDragGestures { change, _ -> pick(change.position.x) } }
                }
            },
    ) {
        val bubbleSize = Size(bubbleText.size.width + 28.dp.toPx(), bubbleText.size.height + 14.dp.toPx())
        val plot = Rect(
            0f, bubbleSize.height + 14.dp.toPx(), size.width - scaleWidth - 8.dp.toPx(),
            size.height - tickTexts.maxOf { it.second.size.height } - 8.dp.toPx(),
        )
        fun y(steps: Long) = plot.bottom - plot.height * steps / top
        listOf(top, top / 2, 0L).forEachIndexed { i, line ->
            drawLine(RoadGrey.copy(alpha = if (line == 0L) 0.7f else 0.3f), Offset(plot.left, y(line)), Offset(plot.right, y(line)), 1.dp.toPx())
            // The goal label wins when the two would touch.
            scale.getOrNull(i)?.takeIf { goal == null || abs(y(goal) - y(line)) > it.size.height }
                ?.let { drawText(it, topLeft = Offset(size.width - it.size.width, y(line) - it.size.height / 2)) }
        }
        if (goal != null && goalText != null) {
            val dashes = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
            drawLine(RoadPaint.copy(alpha = 0.7f), Offset(plot.left, y(goal)), Offset(plot.right, y(goal)), 1.5.dp.toPx(), pathEffect = dashes)
            drawText(goalText, topLeft = Offset(size.width - goalText.size.width, y(goal) - goalText.size.height / 2))
        }
        val slot = plot.width / values.size
        gaps.forEach { hazard(Rect((it.start * slot).coerceAtLeast(0f), plot.top, (it.endInclusive * slot).coerceAtMost(plot.right), plot.bottom)) }
        tickTexts.forEach { (at, text) ->
            val x = (at * slot - text.size.width / 2).coerceIn(0f, plot.right - text.size.width / 2)
            drawText(text, topLeft = Offset(x, plot.bottom + 8.dp.toPx()))
        }
        val wide = minOf(slot * 0.74f, 26.dp.toPx())
        val round = CornerRadius(minOf(4.dp.toPx(), wide / 2))
        values.forEachIndexed { i, steps ->
            val left = i * slot + (slot - wide) / 2
            // A day nobody knows gets a mark of its own, so it does not look like zero.
            if (steps == null && i < until && values.size < 40) drawRect(RoadGrey.copy(alpha = 0.3f), Offset(left, plot.bottom - 4.dp.toPx()), Size(wide, 4.dp.toPx()))
            if (steps != null && steps > 0) {
                val head = minOf(y(steps), plot.bottom - 2.dp.toPx())
                drawPath(Path().apply { addRoundRect(RoundRect(Rect(left, head, left + wide, plot.bottom), round, round)) }, colorOf(i))
            }
        }
        if (shown != null) {
            val x = (shown + 0.5f) * slot
            val point = Offset(x, y(values[shown] ?: 0))
            val tip = bubbleSize.height + 8.dp.toPx()
            drawLine(RoadLine, Offset(x, tip), point, 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
            drawCircle(Asphalt, 7.dp.toPx(), point)
            drawCircle(RoadLine, 5.dp.toPx(), point)
            val left = (x - bubbleSize.width / 2).coerceIn(0f, size.width - bubbleSize.width)
            drawRoundRect(RoadLine, Offset(left, 0f), bubbleSize, CornerRadius(bubbleSize.height / 2))
            val half = 7.dp.toPx()
            val foot = x.coerceIn(left + bubbleSize.height / 2, left + bubbleSize.width - bubbleSize.height / 2)
            drawPath(Path().apply { moveTo(foot - half, bubbleSize.height - 1); lineTo(foot + half, bubbleSize.height - 1); lineTo(x, tip); close() }, RoadLine)
            drawText(bubbleText, topLeft = Offset(left + 14.dp.toPx(), 7.dp.toPx()))
        }
    }
}

/** A month as a calendar. A bigger circle means more steps. Tap a day to open it. */
@Composable
fun MonthCalendar(month: List<LocalDate>, today: LocalDate, firstDay: DayOfWeek, steps: (LocalDate) -> Long?, colorOf: (LocalDate) -> Color, onDay: (LocalDate) -> Unit) {
    val most = month.maxOf { steps(it) ?: 0 }.coerceAtLeast(1)
    val before = Math.floorMod(month.first().dayOfWeek.value - firstDay.value, 7)
    Column(Modifier.fillMaxWidth()) {
        (List(before) { null } + month).chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day -> if (day == null) Spacer(Modifier.weight(1f)) else CalendarDay(day, day == today, day > today, steps(day), most, colorOf(day), onDay) }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        val language = LocalConfiguration.current.locales[0]
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            (0L..6L).map(firstDay::plus).forEach {
                val isToday = it == today.dayOfWeek && today in month
                Text(
                    it.getDisplayName(TextStyle.SHORT, language), Modifier.weight(1f), color = if (isToday) RoadLine else RoadGrey,
                    fontWeight = if (isToday) FontWeight.Black else null, textAlign = TextAlign.Center, maxLines = 1, style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun RowScope.CalendarDay(day: LocalDate, isToday: Boolean, future: Boolean, steps: Long?, most: Long, color: Color, onDay: (LocalDate) -> Unit) {
    val spoken = "${day.format(DateTimeFormatter.ofPattern("d MMMM"))}, ${steps?.let { "$it steps" } ?: "not known"}"
    Box(
        Modifier.weight(1f).aspectRatio(1f)
            .then(if (future) Modifier.clearAndSetSemantics {} else Modifier.clip(CircleShape).clickable { onDay(day) }.clearAndSetSemantics { contentDescription = spoken; role = Role.Button; onClick { onDay(day); true } }),
        Alignment.Center,
    ) {
        val walked = steps != null && steps > 0
        // Area, not width, follows the steps, so twice the steps looks twice as big. The smallest still fits its number.
        if (walked) Canvas(Modifier.matchParentSize()) {
            drawCircle(color, size.minDimension / 2 * sqrt(steps / most.toFloat()).coerceIn(0.5f, 0.98f))
        }
        Text(
            "${day.dayOfMonth}", color = if (walked) Asphalt else if (future) RoadGrey.copy(alpha = 0.5f) else RoadGrey,
            fontWeight = if (isToday) FontWeight.Black else FontWeight.Medium, style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** One plain line: a name, its steps, and a bar as long as its share of [most]. */
@Composable
fun AmountRow(label: String, steps: Long?, most: Long) = Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), color = RoadGrey, style = MaterialTheme.typography.bodyMedium)
        Text(steps?.let { "${NumberFormat.getIntegerInstance().format(it)} steps" } ?: "not known", color = RoadLine, style = MaterialTheme.typography.titleSmall)
    }
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val round = CornerRadius(4.dp.toPx())
        drawRoundRect(RoadGrey.copy(alpha = 0.18f), cornerRadius = round)
        if (steps != null && steps > 0) {
            drawRoundRect(RoadPaint, size = Size((size.width * steps / most.coerceAtLeast(1)).coerceAtLeast(size.height), size.height), cornerRadius = round)
        }
    }
}
