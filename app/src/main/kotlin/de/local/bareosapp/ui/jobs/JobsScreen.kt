package de.local.bareosapp.ui.jobs

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.Job
import de.local.bareos.core.api.JobFilter
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*

class JobsViewModel : ViewModel() {
    var filter by mutableStateOf(JobFilter(days = 7))
        private set
    val loader = Loader<List<Job>>(viewModelScope) {
        val f = filter
        // "Aktiv" und "Fehler" fassen mehrere Zustaende zusammen.
        when (f.status) {
            'R' -> AppGraph.jobs().running(f.name, f.client)
            'f' -> AppGraph.jobs().jobs(f.copy(status = null)).filter { it.status in "fEe" }
            else -> AppGraph.jobs().jobs(f)
        }
    }

    fun apply(f: JobFilter) {
        if (f == filter) return
        filter = f
        loader.reload()
    }
}

private val STATUS_CHOICES = listOf(null to "Alle", 'R' to "Aktiv", 'T' to "OK", 'W' to "Warnung", 'f' to "Fehler", 'A' to "Abgebr.")

@Composable
fun JobsScreen(onJob: (Long) -> Unit, onRun: () -> Unit, initialStatus: Char?, vm: JobsViewModel = viewModel()) {
    var dialog by remember { mutableStateOf(false) }
    LaunchedEffect(initialStatus) {
        if (initialStatus != null) vm.apply(JobFilter(status = initialStatus, days = 1))
        vm.loader.refresh()
    }
    Screen("Jobs", actions = {
        IconButton({ dialog = true }) { Icon(Icons.Default.Search, "Filtern") }
        TextButton(onRun) { Icon(Icons.Default.PlayArrow, null); Text("Starten") }
    }) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp)) {
            STATUS_CHOICES.forEach { (s, label) ->
                FilterChip(vm.filter.status == s, { vm.apply(vm.filter.copy(status = s)) }, { Text(label) })
            }
        }
        val f = vm.filter
        val extra = listOfNotNull(f.name, f.client, f.days?.let { "letzte $it Tage" } ?: "alle Tage").joinToString(" · ")
        Text(extra, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
        LoadView(vm.loader) { jobs ->
            TextList {
                if (jobs.isEmpty()) item { Text("Keine Jobs für diesen Filter.", Modifier.padding(16.dp)) }
                // Ohne Schluessel: neue Jobs erscheinen oben sichtbar.
                items(jobs.size) { i -> JobCard(jobs[i]) { onJob(jobs[i].id) } }
            }
        }
    }
    if (dialog) FilterDialog(vm.filter, { dialog = false }) { vm.apply(it); dialog = false }
}

@Composable
private fun FilterDialog(filter: JobFilter, onDismiss: () -> Unit, onApply: (JobFilter) -> Unit) {
    var name by remember { mutableStateOf(filter.name) }
    var client by remember { mutableStateOf(filter.client) }
    var days by remember { mutableStateOf(filter.days) }
    var options by remember { mutableStateOf<Pair<List<String>, List<String>>?>(null) }
    LaunchedEffect(Unit) {
        options = runCatching { AppGraph.jobs().runOptions().let { it.jobs to it.clients } }.getOrNull()
    }
    val dayLabels = mapOf("1 Tag" to 1, "7 Tage" to 7, "30 Tage" to 30, "1 Jahr" to 365)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filter") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice("Job", name, options?.first.orEmpty(), "Alle") { name = it }
                Choice("Client", client, options?.second.orEmpty(), "Alle") { client = it }
                Choice("Zeitraum", dayLabels.entries.firstOrNull { it.value == days }?.key, dayLabels.keys.toList(), "Alles") { days = dayLabels[it] }
            }
        },
        confirmButton = { TextButton({ onApply(filter.copy(name = name, client = client, days = days)) }) { Text("Anwenden") } },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}
