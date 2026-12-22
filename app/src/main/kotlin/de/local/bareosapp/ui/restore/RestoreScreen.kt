package de.local.bareosapp.ui.restore

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.REPLACE_MODES
import de.local.bareos.core.api.RestoreTargets
import de.local.bareos.core.api.filterBackups
import de.local.bareos.core.api.validPluginOptions
import de.local.bareosapp.ui.*
import de.local.bareosapp.ui.search.HIT_CAP
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun date(epoch: Long) = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(epoch * 1000))

private val REPLACE_LABELS = mapOf(
    "never" to "Nie überschreiben", "ifnewer" to "Wenn Sicherung neuer", "ifolder" to "Wenn Sicherung älter", "always" to "Immer überschreiben",
)

@Composable
fun RestoreScreen(vm: RestoreViewModel = viewModel()) {
    BackHandler(enabled = vm.step != Step.CLIENT) { vm.back() }
    LaunchedEffect(Unit) { vm.targets.refresh() }
    Screen("Restore: ${vm.step.title}", onBack = if (vm.step == Step.CLIENT) null else ({ vm.back(); Unit })) {
        vm.error?.let { message -> ErrorBanner(message) { vm.error = null } }
        when (vm.step) {
            Step.CLIENT -> LoadView(vm.targets) { t ->
                TextList {
                    items(t.clients.size) { i -> Row1(t.clients[i], null) { vm.selectClient(t.clients[i]) } }
                }
            }
            Step.BACKUP -> LoadView(vm.backups) { all ->
                LaunchedEffect(vm.client) { vm.loadStorages() }
                val list = remember(all, vm.filter, vm.storages) { filterBackups(all, vm.filter, vm.storages.orEmpty()) }
                TextList {
                    if (all.isEmpty()) item { Text("Keine Backups für ${vm.client}.", Modifier.padding(16.dp)) }
                    else item { BackupFilterPanel(vm, list.size, all.size) }
                    if (all.isNotEmpty() && list.isEmpty()) item { Text("Kein Backup passt zur Suche.", Modifier.padding(16.dp)) }
                    items(list.size) { i ->
                        val b = list[i]
                        Row1(
                            "${b.start ?: "?"} · ${levelText(b.level)}",
                            "${b.name} · #${b.id} · ${formatCount(b.files)} Dateien · ${formatBytes(b.bytes)}",
                        ) { vm.selectBackup(b) }
                    }
                }
            }
            Step.FILES -> Files(vm)
            Step.TARGET -> LoadView(vm.targets) { Target(vm, it) }
        }
    }
    vm.versions?.let { (key, versions) ->
        AlertDialog(
            onDismissRequest = { vm.versions = null },
            title = { Text("Version wählen") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    versions.forEach { v ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.selection = vm.selection.chooseVersion(key, v.fileId); vm.versions = null }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(vm.selection.fileId(key) == v.fileId, null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(date(v.mtime))
                                Text("Job #${v.jobId} · ${formatBytes(v.size)} · ${v.volume}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (versions.isEmpty()) Text("Keine Versionen gefunden.")
                }
            },
            confirmButton = { TextButton({ vm.versions = null }) { Text("Schließen") } },
        )
    }
    ActionDialog(vm.runner) { vm.reset() }
}

@Composable
private fun Row1(title: String, subtitle: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider()
}

@Composable
private fun ColumnScope.Files(vm: RestoreViewModel) {
    OutlinedTextField(
        vm.query, { vm.query = it; if (it.isEmpty()) vm.closeSearch() },
        Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
        label = { Text("Datei suchen (z. B. *.docx)") },
        trailingIcon = { if (vm.query.isNotEmpty()) IconButton(vm::closeSearch) { Icon(Icons.Default.Clear, "Suche beenden") } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { vm.runSearch() }),
    )
    if (vm.searchActive) SearchHits(vm) else Text(
        vm.path.drop(1).joinToString("") { it.name }.ifEmpty { "(Wurzel)" },
        Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall,
    )
    Box(Modifier.weight(1f)) {
        if (vm.searchActive) SearchResults(vm) else LoadView(vm.listing) { l ->
            TextList {
                items(l.dirs.size) { i ->
                    val d = l.dirs[i]
                    Entry(d.name, "Ordner", vm.selection.hasDir(d.pathId), { vm.selection = vm.selection.toggleDir(d.pathId) }) { vm.open(d) }
                }
                items(l.files.size) { i ->
                    val f = l.files[i]
                    val key = "${f.pathId}/${f.name}"
                    Entry(
                        f.name, "${formatBytes(f.size)} · ${date(f.mtime)}", vm.selection.hasFile(key),
                        { vm.selection = vm.selection.toggleFile(key, f.fileId) },
                        versions = { vm.showVersions(f) },
                    ) { vm.selection = vm.selection.toggleFile(key, f.fileId) }
                }
                if (l.moreDirs || l.moreFiles) item {
                    TextButton(vm::loadMore, Modifier.fillMaxWidth(), enabled = !vm.loadingMore) {
                        Text(if (vm.loadingMore) "Lädt …" else "Mehr laden")
                    }
                }
                if (l.dirs.isEmpty() && l.files.isEmpty()) item { Text("Leerer Ordner.", Modifier.padding(16.dp)) }
            }
        }
    }
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(vm.selection.summary, Modifier.weight(1f))
            Button(vm::toTarget, enabled = !vm.selection.isEmpty) { Text("Weiter") }
        }
    }
}

/** Statuszeile der Suche; die Treffer selbst stehen im Bereich darunter. */
@Composable
private fun SearchHits(vm: RestoreViewModel) {
    val s = vm.searcher
    Column(Modifier.padding(horizontal = 12.dp)) {
        Text(
            "${s.hits.size} Treffer · ${s.done} von ${s.total} Jobs des Standes" + if (s.running) " …" else "",
            style = MaterialTheme.typography.bodySmall,
        )
        if (s.running) LinearProgressIndicator({ if (s.total == 0) 0f else s.done / s.total.toFloat() }, Modifier.fillMaxWidth())
        if (s.capped) Text("Nur die ersten $HIT_CAP Treffer. Bitte genauer suchen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        s.problems.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun SearchResults(vm: RestoreViewModel) {
    val s = vm.searcher
    val sorted = remember(s.hits) { s.hits.sortedWith(compareBy({ it.path }, { -it.jobId })) }
    TextList {
        items(sorted.size) { i ->
            val h = sorted[i]
            val d = vm.detailOf(h)
            Row(Modifier.fillMaxWidth().clickable { vm.toggleHit(h) }.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(vm.hitChecked(h), { vm.toggleHit(h) })
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(h.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(h.dir, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Job #${h.jobId}" + (d?.let { " · ${formatBytes(it.size)} · ${date(it.mtime)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
        }
        if (!s.running && s.finished && sorted.isEmpty()) item { Text("Keine Datei gefunden.", Modifier.padding(16.dp)) }
    }
}

@Composable
private fun Entry(name: String, info: String, checked: Boolean, onCheck: () -> Unit, versions: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, { onCheck() })
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(name, fontWeight = if (versions == null) FontWeight.SemiBold else FontWeight.Normal)
            Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (versions != null) TextButton(versions) { Text("Versionen") }
    }
    HorizontalDivider()
}

@Composable
private fun Target(vm: RestoreViewModel, targets: RestoreTargets) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Auswahl: ${vm.selection.summary} von ${vm.client}")
        Choice("Ziel-Client", vm.restoreClient, targets.clients) { vm.restoreClient = it.orEmpty() }
        Choice("Restore-Job", vm.restoreJob, targets.restoreJobs) { vm.restoreJob = it }
        OutlinedTextField(vm.where, { vm.where = it }, Modifier.fillMaxWidth(), label = { Text("Zielpfad") })
        Choice("Vorhandene Dateien", REPLACE_LABELS[vm.replace], REPLACE_LABELS.values.toList()) { label ->
            vm.replace = REPLACE_MODES.first { REPLACE_LABELS[it] == label }
        }
        val pluginOk = validPluginOptions(vm.pluginOptions.trim())
        OutlinedTextField(
            vm.pluginOptions, { vm.pluginOptions = it }, Modifier.fillMaxWidth(), label = { Text("Plugin-Optionen (optional)") },
            isError = !pluginOk, supportingText = if (pluginOk) null else ({ Text("Ohne Leerzeichen, Anführungszeichen und \\") }),
        )
        Spacer(Modifier.height(16.dp))
        Button({ confirm = true }, Modifier.fillMaxWidth(), enabled = vm.canStart && pluginOk) { Text("Wiederherstellen …") }
    }
    if (confirm) Confirm(
        "Restore starten?",
        "Von: ${vm.client} (Backup #${vm.backup?.id}, ${vm.backup?.start})\nAuswahl: ${vm.selection.summary}\n" +
            "Nach: ${vm.restoreClient}:${vm.where}\nRestore-Job: ${vm.restoreJob}\n${REPLACE_LABELS[vm.replace]}" +
            vm.pluginOptions.trim().let { if (it.isEmpty()) "" else "\nPlugin-Optionen: $it" },
        "Starten", vm::start, { confirm = false },
    )
}
