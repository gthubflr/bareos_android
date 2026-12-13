package de.local.bareosapp.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.Job
import de.local.bareos.core.api.JobFilter
import de.local.bareos.core.api.JobsApi
import de.local.bareos.core.session.BareosError
import de.local.bareos.core.api.Totals
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import kotlinx.coroutines.delay

data class Counts(val ok: Int, val warning: Int, val failed: Int, val running: Int, val canceled: Int)

fun countByState(jobs: List<Job>) = Counts(
    ok = jobs.count { it.status == 'T' },
    warning = jobs.count { it.status == 'W' },
    failed = jobs.count { it.status in "fEe" },
    running = jobs.count { it.status in "RC" },
    canceled = jobs.count { it.status == 'A' },
)

data class Dashboard(val running: List<Job>, val lastDay: Counts, val totals: Totals?, val lastPerJob: List<Job>)

/** Zusatzangaben duerfen fehlen, ohne dass die ganze Uebersicht ausfaellt. */
private suspend fun <T> allowed(block: suspend () -> T): T? = try {
    block()
} catch (e: BareosError.AccessDenied) {
    null
}

suspend fun loadDashboard(api: JobsApi) = Dashboard(
    api.running(), countByState(api.jobs(JobFilter(days = 1))), allowed { api.totals() }, allowed { api.lastPerJob() }.orEmpty(),
)

class DashboardViewModel : ViewModel() {
    val loader = Loader(viewModelScope) { loadDashboard(AppGraph.jobs()) }
}

@Composable
fun DashboardScreen(onJob: (Long) -> Unit, onStatus: (Char) -> Unit, vm: DashboardViewModel = viewModel()) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        // Nur solange sichtbar; bei laufenden Jobs alle 5 s.
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                vm.loader.refresh()
                delay(5_000)
                while ((vm.loader.state.value as? Load.Data)?.let { it.value.running.isEmpty() && it.error == null } == true) delay(5_000)
            }
        }
    }
    Screen("Übersicht") {
        LoadView(vm.loader) { d ->
            TextList {
                item { Section("Letzte 24 Stunden") }
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
                        Tile("OK", d.lastDay.ok, StatusColors.ok) { onStatus('T') }
                        Tile("Warnung", d.lastDay.warning, StatusColors.warning) { onStatus('W') }
                        Tile("Fehler", d.lastDay.failed, StatusColors.failed) { onStatus('f') }
                        Tile("Aktiv", d.running.size, StatusColors.running) { onStatus('R') }
                    }
                }
                d.totals?.let { t ->
                    item {
                        Text(
                            "Gesamt: ${formatCount(t.jobs)} Jobs · ${formatBytes(t.bytes)} · ${formatCount(t.files)} Dateien",
                            Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                item { Section("Laufende Jobs") }
                if (d.running.isEmpty()) item { Text("Zurzeit läuft nichts.", Modifier.padding(horizontal = 12.dp)) }
                items(d.running.size) { i -> JobCard(d.running[i]) { onJob(d.running[i].id) } }
                item { Section("Letzter Stand je Job") }
                items(d.lastPerJob.size) { i -> JobCard(d.lastPerJob[i]) { onJob(d.lastPerJob[i].id) } }
            }
        }
    }
}

@Composable
fun Section(title: String) {
    Text(title, Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun RowScope.Tile(label: String, count: Int, color: Color, onClick: () -> Unit) {
    Card(Modifier.weight(1f).clickable(onClick = onClick)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(count.toString(), style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
