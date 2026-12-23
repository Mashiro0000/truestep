package com.truestep.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.truestep.core.Gap
import com.truestep.core.walks
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/** Invented numbers for checking the design. Never touches the database. `--ef hour 17.5` sets the time of day. */
class SampleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0))
        // Invented numbers may show over the lock screen. Real steps may not.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && !intent.getBooleanExtra("real", false)) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        val hour = intent.getFloatExtra("hour", 17.4f)
        val today = LocalDate.now()
        val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val now = start + (hour * 3_600_000).toLong()
        val times = listOf(Triple(6.6f, 2100, 112), Triple(9.1f, 640, 94), Triple(13.2f, 380, 88), Triple(hour - 0.25f, 1500, 104))
            .filter { it.first + 0.2f < hour }
            .flatMap { (at, count, cadence) -> List(count) { start + (at * 3_600_000).toLong() + it * 60_000L / cadence } }
            .filter { it <= now } .let { it + List(24) { i -> now - (23 - i) * 560L } }.sorted()
        val random = Random(7)
        val week = List(DAYS_SHOWN - 1) { day ->
            List(96) { q -> if (day < DAYS_SHOWN - 28) null else if (q / 4 in listOf(7, 9, 18)) random.nextLong(100, 700) else if (q / 4 in 6..21) random.nextLong(0, 100) else 0L }
        }
        val quarters = List(96) { q -> if (q > hour * 4) null else times.count { (it - start) / 900_000 == q.toLong() } + if (q in 24..90) q % 5 * 6L else 0L }
        setContent {
            // `--ef zoom 0.5` fits a whole page in one picture.
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * intent.getFloatExtra("zoom", 1f), density.fontScale * intent.getFloatExtra("text", 1f))) {
            TrueStepTheme(!intent.getBooleanExtra("light", false)) {
                // `--ez real true` shows the real screen, to open any page without tapping.
                if (intent.getBooleanExtra("real", false)) return@TrueStepTheme StepsScreen(true, intent.getIntExtra("page", 0), intent.getIntExtra("view", 0)) {}
                Pages(
                    Activity(
                        now, today, week + listOf(quarters), start - 27 * 86_400_000L, start - 3 * 86_400_000L, times, walks(times),
                        listOf(Gap(start + 39_600_000, start + 45_000_000)), true,
                    ),
                    onStart = {}, notice = { Text("SAMPLE DATA: these numbers are invented to test the design.") }, startPage = intent.getIntExtra("page", 0), startView = intent.getIntExtra("view", 0), walksOn = { if (it == today) walks(times) else emptyList() },
                ) { HeadedPage("Proof") { Quiet("Not part of the sample.") } }
            }
            }
        }
    }
}
