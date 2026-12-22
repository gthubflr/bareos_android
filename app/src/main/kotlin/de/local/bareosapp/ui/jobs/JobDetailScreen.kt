package de.local.bareosapp.ui.jobs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.Job
import de.local.bareos.core.api.LogLine
import de.local.bareos.core.session.BareosError
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import kotlinx.coroutines.delay

data class JobDetail(val job: Job, val log: List<LogLine>, val more: Boolean)

class JobDetailViewModel : ViewModel() {
    var id = 0L
    private var pager = newPager()
    private var wantAll = false
    val runner = ActionRunner(viewModelScope)
    var loadError by mutableStateOf<String?>(null)

    private fun newPager() = LogPager { limit, offset -> AppGraph.jobs().log(id, limit, offset) }

    val loader = Loader(viewModelScope) {
        val job = AppGraph.jobs().job(id) ?: throw BareosError.CommandFailed("Job $id nicht gefunden")
        val fresh = newPager()
        val target = pager.lines.size
        // Bereits geladenen Umfang erneut holen
        do { fresh.loadMore() } while (fresh.hasMore && (wantAll || fresh.lines.size < target))
        pager = fresh
        JobDetail(job, fresh.lines, fresh.hasMore)
    }

    fun loadMore(all: Boolean) {
        if (all) wantAll = true
        viewModelScope.launchSafe({ loadError = it.userMessage() }) {
            val target = pager
            if (all) target.loadAll() else target.loadMore()
            // erst nach dem Laden lesen: Status kann sich inzwischen geaendert haben
            val current = (loader.state.value as? Load.Data)?.value ?: return@launchSafe
            if (target === pager) loader.set(current.copy(log = target.lines, more = target.hasMore))
        }
    }
}

@Composable
fun JobDetailScreen(id: Long, onBack: () -> Unit, onFiles: (Long) -> Unit = {}, vm: JobDetailViewModel = viewModel()) {
    vm.id = id
    var search by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.loader.refresh()
            while (true) {
                delay(5_000)
                val s = (vm.loader.state.value as? Load.Data)?.value
                if (s != null && s.job.status in "RCFSmMsjcdtp") vm.loader.refresh()
            }
        }
    }
    Screen("Job #$id", onBack, actions = { IconButton(vm.loader::refresh) { Icon(Icons.Default.Refresh, "Aktualisieren") } }) {
        vm.loadError?.let { message -> ErrorBanner(message) { vm.loadError = null; vm.loader.refresh() } }
        LoadView(vm.loader) { d ->
            val job = d.job
            val active = job.status in "RCFSmMsjcdtp"
            val shown = if (search.isBlank()) d.log else d.log.filter { it.text.contains(search, ignoreCase = true) }
            TextList {
                item {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        Row {
                            Text(job.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            StatusChip(job.status)
                        }
                        listOfNotNull(
                            "Client: ${job.client}", "Level: ${levelText(job.level)}",
                            job.start?.let { "Start: $it" }, job.end?.takeIf { it.isNotBlank() && !active }?.let { "Ende: $it" },
                            job.duration?.let { "Dauer: $it" }, "${formatBytes(job.bytes)} · ${formatCount(job.files)} Dateien · ${job.errors} Fehler",
                            job.pool?.let { "Pool: $it" }, job.fileset?.let { "FileSet: $it" },
                        ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                            if (active) Button({ confirm = "cancel" }, colors = ButtonDefaults.buttonColors(containerColor = StatusColors.failed)) { Text("Abbrechen") }
                            else OutlinedButton({ confirm = "rerun" }) { Text("Erneut ausführen") }
                            if (job.type == "B" && job.files > 0) OutlinedButton({ onFiles(id) }) { Text("Dateien") }
                        }
                        OutlinedTextField(
                            search,
                            { search = it; if (it.isNotBlank() && d.more) vm.loadMore(all = true) },
                            Modifier.fillMaxWidth(), singleLine = true, label = { Text("Im Joblog suchen") },
                        )
                        if (search.isNotBlank()) Text(
                            "${shown.size} Treffer" + if (d.more) " (lädt noch …)" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                items(shown.size) { i -> LogEntry(shown[i]) }
                if (d.more && search.isBlank()) item {
                    TextButton({ vm.loadMore(all = false) }, Modifier.fillMaxWidth()) { Text("Mehr laden") }
                }
                if (d.log.isEmpty()) item { Text("Noch keine Logzeilen.", Modifier.padding(12.dp)) }
            }
        }
    }
    confirm?.let { action ->
        val cancel = action == "cancel"
        Confirm(
            if (cancel) "Job abbrechen?" else "Job erneut ausführen?",
            "Job #$id", if (cancel) "Job abbrechen" else "Ausführen",
            onConfirm = {
                vm.runner.start {
                    if (cancel) { AppGraph.jobs().cancel(id); "Abbruch angefordert." }
                    else AppGraph.jobs().rerun(id)?.let { "Neuer Job #$it gestartet." } ?: "Befehl ausgeführt."
                }
            },
            onDismiss = { confirm = null },
        )
    }
    ActionDialog(vm.runner) { vm.loader.refresh() }
}

@Composable
fun LogEntry(line: LogLine) {
    val problem = isProblem(line.text)
    Column(
        Modifier.fillMaxWidth()
            .background(if (problem) MaterialTheme.colorScheme.errorContainer else androidx.compose.ui.graphics.Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 3.dp)
    ) {
        Text(line.time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(line.text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp) }
    }
}
