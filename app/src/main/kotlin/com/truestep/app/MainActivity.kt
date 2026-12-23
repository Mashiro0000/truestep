package com.truestep.app

import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.truestep.core.KeySensor
import com.truestep.core.SensorInfo
import com.truestep.core.SensorReport
import com.truestep.core.describeFifo
import com.truestep.core.describeMinDelay

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        resumeCounting(this) // Android always allows this while the app is open.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // White status bar icons: every page starts with a dark road or sky.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT))
        val report = readSensorReport(this)
        setContent {
            TrueStepTheme {
                if (intent.action == Intent.ACTION_VIEW_PERMISSION_USAGE) return@TrueStepTheme PrivacyScreen()
                var showSensors by rememberSaveable { mutableStateOf(false) }
                BackHandler(showSensors) { showSensors = false }
                if (showSensors) SensorScreen(report, onBack = { showSensors = false }, onExport = { shareReport(this, report) })
                else StepsScreen(report.matching(KeySensor.STEP_COUNTER).isNotEmpty(), onShowSensors = { showSensors = true })
            }
        }
    }
}

@Composable
private fun PrivacyScreen() {
    Surface {
        HeadedPage("Your steps stay on this phone") {
            Text("TrueStep reads the steps this phone saves in Health Connect and compares them with its own count. It only reads steps, and it does not change anything in Health Connect.")
            Text("TrueStep has no account, no ads and no internet access.")
        }
    }
}

@Composable
private fun SensorScreen(report: SensorReport, onBack: () -> Unit, onExport: () -> Unit) {
    Scaffold(topBar = { PageHeading("Sensors in this phone") }) { insets ->
        LazyColumn(
            modifier = Modifier.padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val found = KeySensor.entries.count { report.matching(it).isNotEmpty() }
                TextButton(onBack) { Text("Back to steps") }
                Text("${report.model}, Android ${report.androidVersion}, patch ${report.securityPatch}")
                Text("${report.sensors.size} sensors listed. $found of ${KeySensor.entries.size} key sensors found.")
                Button(onExport, Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Export") }
            }
            item { SectionTitle("Key sensors") }
            items(KeySensor.entries) { KeySensorCard(it, report.matching(it)) }
            item { SectionTitle("All other sensors") }
            items(report.others()) { sensor ->
                Card(Modifier.fillMaxWidth()) { SensorDetails(sensor, Modifier.padding(16.dp)) }
            }
        }
    }
}

@Composable
private fun KeySensorCard(key: KeySensor, matches: List<SensorInfo>) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            if (matches.isEmpty()) colors.errorContainer else colors.primaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            val status = if (matches.isEmpty()) "Not available" else "Found"
            Text("${key.label}: $status", style = MaterialTheme.typography.titleLarge)
            Text(key.purpose)
            if (matches.isEmpty()) Text("Reason: Android does not list this sensor on this phone.")
            matches.forEach { SensorDetails(it) }
        }
    }
}

@Composable
private fun SensorDetails(sensor: SensorInfo, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(sensor.name, style = MaterialTheme.typography.titleMedium)
        Text(
            """
            Vendor: ${sensor.vendor}
            Type: ${sensor.typeName} (${sensor.type})
            Resolution: ${sensor.resolution}
            Minimum delay: ${describeMinDelay(sensor.minDelayUs)}
            Power: ${sensor.powerMa} mA
            FIFO size: ${describeFifo(sensor)}
            Wake-up: ${if (sensor.wakeUp) "yes, can wake a sleeping phone" else "no"}
            """.trimIndent(),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
