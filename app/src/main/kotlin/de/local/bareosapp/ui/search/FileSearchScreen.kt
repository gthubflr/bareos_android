package de.local.bareosapp.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.*
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun fileDate(epoch: Long) = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(epoch * 1000))

private val PERIODS = linkedMapOf("Letzter Tag" to 1, "7 Tage" to 7, "30 Tage" to 30, "90 Tage" to 90, "1 Jahr" to 365, "Alles" to 0)
private val MAX_JOBS = listOf(10, 25, 50, 100, 200)
private val LEVELS = listOf("F" to "Full", "D" to "Differential", "I" to "Incremental")

class FileSearchViewModel : ViewModel() {
    var pattern by mutableStateOf("")
    var client by mutableStateOf<String?>(null)
    var period by mutableStateOf("30 Tage")
    var levels by mutableStateOf(setOf<String>())
    var maxJobs by mutableIntStateOf(25)
    val searcher = FileSearcher(viewModelScope)
    var jobs by mutableStateOf<Map<Long, Job>>(emptyMap())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var more by mutableStateOf(0)       // Jobs ausserhalb der Obergrenze
        private set
    var preparing by mutableStateOf(false)
        private set
    val clients = Loader(viewModelScope) { AppGraph.restore().targets().clients }
    var detail by mutableStateOf<Pair<FileHit, FileDetail?>?>(null)

    fun start() {
        if (preparing || searcher.running) return
        error = null
        searcher.clear()
        preparing = true
        viewModelScope.launchSafe({ error = it.userMessage(); preparing = false }) {
            val days = PERIODS[period] ?: 30
            val all = AppGraph.jobs().jobs(JobFilter(client = client, days = days.takeIf { it > 0 }))
                .filter { it.type == "B" && it.status in "TWE" && it.files > 0 }
                .filter { levels.isEmpty() || (if (it.level == "f") "F" else it.level) in levels }
            val chosen = all.take(maxJobs)
            more = all.size - chosen.size
            jobs = chosen.associateBy { it.id }
            preparing = false
            if (chosen.isEmpty()) error = "Keine passenden Backup-Jobs im gewählten Zeitraum."
            else searcher.start(chosen.map { it.id }, pattern)
        }
    }

    fun showDetail(hit: FileHit) {
        detail = hit to null
        viewModelScope.launchSafe({ error = it.userMessage() }) {
            val d = AppGraph.files().detail(hit)
            if (detail?.first == hit) detail = hit to d
        }
    }
}

@Composable
fun FileSearchScreen(onBack: () -> Unit, onJob: (Long) -> Unit, vm: FileSearchViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.clients.refresh() }
    val s = vm.searcher
    Screen("Dateisuche", onBack) {
        vm.error?.let { ErrorBanner(it) { vm.start() } }
        TextList {
            item {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    OutlinedTextField(
                        vm.pattern, { vm.pattern = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Datei (z. B. *.docx oder rechnung*)") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { vm.start() }),
                    )
                    val names = (vm.clients.state.value as? Load.Data)?.value.orEmpty()
                    Choice("Client", vm.client, names, "Alle") { vm.client = it }
                    Choice("Zeitraum", vm.period, PERIODS.keys.toList()) { vm.period = it ?: vm.period }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LEVELS.forEach { (code, label) ->
                            FilterChip(code in vm.levels, { vm.levels = if (code in vm.levels) vm.levels - code else vm.levels + code }, { Text(label, maxLines = 1) })
                        }
                    }
                    Choice("Höchstens Jobs durchsuchen", vm.maxJobs.toString(), MAX_JOBS.map { it.toString() }) { vm.maxJobs = it?.toIntOrNull() ?: vm.maxJobs }
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Button({ vm.start() }, enabled = !s.running && !vm.preparing) { Text("Suchen") }
                        if (s.running) TextButton(s::cancel) { Text("Abbrechen") }
                    }
                    if (vm.preparing) Text("Jobs werden ermittelt …", style = MaterialTheme.typography.bodySmall)
                    if (s.running || s.finished) {
                        Text(
                            "${s.hits.size} Treffer · ${s.done} von ${s.total} Jobs durchsucht" + if (s.running) " …" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (s.running) LinearProgressIndicator({ if (s.total == 0) 0f else s.done / s.total.toFloat() }, Modifier.fillMaxWidth())
                    }
                    if (s.capped) Text("Es werden nur die ersten $HIT_CAP Treffer gezeigt. Bitte genauer suchen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    if (vm.more > 0 && s.finished) Text("${vm.more} ältere Jobs wurden nicht durchsucht (Obergrenze).", style = MaterialTheme.typography.bodySmall)
                    s.problems.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    if (s.finished && s.hits.isEmpty() && s.problems.isEmpty()) Text("Keine Datei gefunden.", Modifier.padding(vertical = 8.dp))
                }
            }
            // Neueste Sicherung zuerst
            val sorted = s.hits.sortedWith(compareByDescending<FileHit> { it.jobId }.thenBy { it.path })
            items(sorted.size) { i ->
                val h = sorted[i]
                val job = vm.jobs[h.jobId]
                Column(Modifier.fillMaxWidth().clickable { vm.showDetail(h) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(h.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(h.dir, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Job #${h.jobId} · ${job?.client ?: "?"} · ${job?.level?.let(::levelText) ?: "?"} · ${job?.start ?: "?"}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }
        }
    }
    vm.detail?.let { (hit, d) ->
        val job = vm.jobs[hit.jobId]
        AlertDialog(
            onDismissRequest = { vm.detail = null },
            title = { Text(hit.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text("Pfad: ${hit.dir}")
                    Text("Job: #${hit.jobId}${job?.let { " (${it.name})" }.orEmpty()}")
                    job?.let { Text("Client: ${it.client}") }
                    job?.let { Text("Backup: ${it.start} · ${levelText(it.level)}") }
                    if (d != null) { Text("Größe: ${formatBytes(d.size)}"); Text("Geändert: ${fileDate(d.mtime)}") }
                    else Text("Details werden geladen …", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ vm.detail = null; onJob(hit.jobId) }) { Text("Zum Job") } },
            dismissButton = { TextButton({ vm.detail = null }) { Text("Schließen") } },
        )
    }
}
