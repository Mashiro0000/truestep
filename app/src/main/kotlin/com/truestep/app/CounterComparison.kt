package com.truestep.app

import android.content.Intent
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Copies sources B and C each time the app opens. */
@Composable
fun CopyOtherCounters() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { withContext(Dispatchers.IO) { PhoneSources.sync(context) } }
    }
}

/** Today's sources A, B and C, always as separate totals. */
@Composable
fun CounterComparison(phone: DayTotal, dayStart: Long, time: (Long) -> String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val totals by remember(dayStart) { StepDatabase.dao(context).copiedSince(dayStart) }.collectAsStateWithLifecycle(emptyList())
    val states by PhoneSources.states.collectAsStateWithLifecycle()
    var refused by remember { mutableStateOf(false) }
    suspend fun refresh() = withContext(Dispatchers.IO) { PhoneSources.sync(context) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { allowed ->
        refused = !allowed
        scope.launch { refresh() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SectionTitle("Three counters, compared")
            TextButton({ scope.launch { refresh() } }) { Text("Refresh") }
        }
        CounterRow("A", "Phone step counter", phone.steps, phone.lastMs?.let { "Updated ${time(it)}" } ?: "Not started")
        listOf(GOOGLE_RECORDER to "Google recorder", HEALTH_CONNECT to "Health Connect").forEach { (source, name) ->
            val state = states[source]
            HorizontalDivider()
            CounterRow(
                source,
                name,
                if (state?.checkedMs == null) null else totals.find { it.source == source }?.steps ?: 0,
                state?.problem ?: state?.checkedMs?.let { "Updated ${time(it)}" } ?: "Reading…",
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasHealthConnectSteps() && !canReadHealthConnect(context)) {
            if (refused) {
                OutlinedButton({
                    context.startActivity(
                        Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS).putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName),
                    )
                }) { Text("Open Health Connect settings") }
            } else {
                OutlinedButton({ ask.launch(HealthPermissions.READ_STEPS) }) { Text("Allow Health Connect steps") }
            }
        }
        Quiet("These are three counts of the same steps, so they are never added together. They may have started at different times, so today's totals can differ.")
    }
}

@Composable
private fun CounterRow(letter: String, name: String, steps: Long?, detail: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("$letter  $name", style = MaterialTheme.typography.titleSmall)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            steps?.let(NumberFormat.getIntegerInstance()::format) ?: "–",
            fontWeight = FontWeight.Black,
            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
        )
    }
}
