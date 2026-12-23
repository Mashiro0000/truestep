package com.truestep.app

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.truestep.core.Config
import com.truestep.core.cadenceNow
import com.truestep.core.usualStepsBefore
import kotlin.math.PI
import kotlin.math.abs

/** One number, one sentence and three small facts. Everything else is on the Activity page. */
@Composable
fun HomePage(activity: Activity, onStart: () -> Unit, onOpenActivity: () -> Unit, notice: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val window = LocalActivity.current?.window
    DisposableEffect(window, light) {
        // The only page without a dark heading, so in light mode its status bar icons must be dark.
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.isAppearanceLightStatusBars = light
        onDispose { bars?.isAppearanceLightStatusBars = false }
    }
    Column(
        Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).fillMaxWidth().statusBarsPadding().padding(24.dp, 16.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Today", style = MaterialTheme.typography.headlineSmall.copy(fontFamily = RoadLettering, fontWeight = FontWeight.Bold))
            Status(activity)
        }
        RoadRing(activity.steps, onOpenActivity, Modifier.padding(vertical = 24.dp).widthIn(max = 320.dp).fillMaxWidth())
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp), Alignment.CenterHorizontally) {
            notice()
            if (activity.counting) {
                Text(sentence(activity), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            } else {
                Button(onStart, Modifier.fillMaxWidth().heightIn(56.dp), colors = ButtonDefaults.buttonColors(RoadPaint, Asphalt)) {
                    Text("Start counting", style = MaterialTheme.typography.titleMedium)
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                val quarters = activity.days.last()
                val most = quarters.maxOf { it ?: 0 }
                Small(minutes(activity.walks.sumOf { it.minutes }), "walking")
                Small(number((Config.DAILY_GOAL - activity.steps).coerceAtLeast(0)), "steps to goal")
                Small(if (most > 0) clockTime(quarters.indexOf(most)) else "–", "busiest time")
            }
        }
    }
}

/** Says "Counting", or the live pace while the user is moving. */
@Composable
private fun Status(activity: Activity) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    val cadence = cadenceNow(activity.stepTimes, activity.nowMs)
    Box(Modifier.size(10.dp).background(if (activity.counting) RoadPaint else RoadGrey, CircleShape))
    Text(
        if (!activity.counting) "Not counting" else if (cadence == null) "Counting" else "$cadence steps a minute",
        style = MaterialTheme.typography.labelLarge,
    )
}

/** The one thing worth knowing now. Compared up to the last full 15 minutes, and only when today is known from midnight. */
private fun sentence(activity: Activity): String {
    if (activity.steps >= Config.DAILY_GOAL) return "You reached your goal today"
    val today = activity.days.last()
    val done = ((activity.nowMs - startOf(activity.today)) / 900_000).toInt().coerceAtMost(95)
    val usual = usualStepsBefore(done, activity.fullDays.takeLast(Config.USUAL_DAYS).map(activity::quarters))
    if (usual == null || today[0] == null) return "After ${Config.MIN_USUAL_DAYS} full days, you can compare with your usual day here"
    val more = today.take(done).sumOf { it ?: 0 } - usual
    return when {
        more == 0L -> "The same as you usually have by ${clockTime(done)}"
        more > 0 -> "${number(more)} more than you usually have by ${clockTime(done)}"
        else -> "${number(-more)} fewer than you usually have by ${clockTime(done)}"
    }
}

@Composable
private fun RowScope.Small(value: String, label: String) =
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, maxLines = 1, style = MaterialTheme.typography.titleLarge.copy(fontFamily = RoadLettering, fontWeight = FontWeight.Bold))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
    }

/** The goal as a road loop. It is painted yellow as the user walks, and its lane marks move with every step. */
@Composable
private fun RoadRing(steps: Long, onClick: () -> Unit, modifier: Modifier) {
    val travelled = remember { Animatable(steps.toFloat()) }
    LaunchedEffect(steps) {
        // Loading a whole day at once must not spin the road.
        if (abs(steps - travelled.value) > 40) travelled.snapTo(steps.toFloat())
        else travelled.animateTo(steps.toFloat(), tween(900, easing = LinearOutSlowInEasing))
    }
    val road = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Asphalt else Color(0xFF2A2E34)
    Box(
        modifier.aspectRatio(1f).clip(CircleShape).clickable(onClick = onClick).clearAndSetSemantics {
            contentDescription = "${number(steps)} steps today. Your goal is ${number(Config.DAILY_GOAL)}."
            role = Role.Button
            onClick("Open today's activity") { onClick(); true }
        },
        Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) { loop(travelled.value, road) }
        Column(Modifier.fillMaxWidth(0.66f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                number(steps),
                autoSize = TextAutoSize.StepBased(maxFontSize = 84.sp),
                maxLines = 1,
                style = TextStyle(fontFamily = RoadLettering, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text("of ${number(Config.DAILY_GOAL)} steps", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun DrawScope.loop(steps: Float, road: Color) {
    val wide = 30.dp.toPx()
    val box = Size(size.width - wide, size.height - wide)
    val corner = Offset(wide / 2, wide / 2)
    fun arc(color: Color, sweep: Float, stroke: Stroke) = drawArc(color, -90f, sweep, false, corner, box, style = stroke)
    val done = 360 * (steps / Config.DAILY_GOAL).coerceIn(0f, 1f)
    arc(road, 360f, Stroke(wide))
    // 48 lane marks fit the loop exactly, so there is no seam. Two steps move them by one mark.
    val mark = (PI * box.width / 48).toFloat()
    val lane = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(mark * 0.45f, mark * 0.55f), -(steps / 2 % 1f) * mark))
    arc(RoadLine.copy(alpha = 0.45f), 360f, lane)
    if (done > 0) {
        arc(RoadPaint, done, Stroke(wide, cap = StrokeCap.Round))
        arc(Asphalt.copy(alpha = 0.7f), done, lane)
    }
}
