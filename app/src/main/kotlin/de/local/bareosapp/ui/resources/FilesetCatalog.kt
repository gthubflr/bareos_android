package de.local.bareosapp.ui.resources

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.local.bareos.core.api.DirEntry
import de.local.bareos.core.api.FileEntry
import de.local.bareos.core.api.Job
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import de.local.bareosapp.ui.search.fileDate

internal data class Folder(val pathId: Long?, val name: String)
internal data class Content(val dirs: List<DirEntry>, val files: List<FileEntry>, val more: Boolean)

/** Was das letzte Full-Backup mit diesem FileSet gesichert hat, aus dem Katalog (nur lesend). */
internal class FilesetCatalogViewModel : ViewModel() {
    var fileset = ""
    var job by mutableStateOf<Job?>(null)
        private set
    var path by mutableStateOf(listOf(Folder(null, "/")))
        private set
    private var jobIds = ""
    val backups = Loader(viewModelScope) { AppGraph.restore().latestFullByFileset(fileset) }
    val listing = Loader(viewModelScope) {
        val api = AppGraph.restore()
        if (jobIds.isEmpty()) jobIds = api.jobIds(job!!.id)
        val dirs = api.dirs(jobIds, path.last().pathId, 500)
        val files = path.last().pathId?.let { api.files(jobIds, it, 500) }
        Content(dirs.entries, files?.entries.orEmpty(), dirs.hasMore || files?.hasMore == true)
    }

    fun choose(j: Job) { job = j; jobIds = ""; path = listOf(Folder(null, "/")); listing.reload() }
    fun open(d: DirEntry) { path = path + Folder(d.pathId, d.name); listing.reload() }

    /** false: ganz zurueck zur Fileset-Ansicht. */
    fun back(): Boolean = when {
        path.size > 1 -> { path = path.dropLast(1); listing.reload(); true }
        job != null -> { job = null; true }
        else -> false
    }
}

@Composable
internal fun FilesetCatalogScreen(fileset: String, onClose: () -> Unit, vm: FilesetCatalogViewModel = viewModel(key = "catalog-$fileset")) {
    vm.fileset = fileset
    LaunchedEffect(fileset) { vm.backups.refresh() }
    val back = { if (!vm.back()) onClose() }
    BackHandler(onBack = back)
    Screen("Zuletzt gesichert: $fileset", back) {
        val job = vm.job
        if (job == null) LoadView(vm.backups) { list ->
            TextList {
                item { Text("Neuestes Full-Backup je Client. Das zeigt den Stand des letzten Laufs, nicht die heutige Listendatei.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) }
                items(list.size) { i ->
                    val j = list[i]
                    ListItem(
                        headlineContent = { Text(j.client) },
                        supportingContent = { Text("Job #${j.id} · ${j.start} · ${formatCount(j.files)} Dateien") },
                        modifier = Modifier.clickable { vm.choose(j) },
                    )
                    HorizontalDivider()
                }
                if (list.isEmpty()) item { Text("Kein erfolgreiches Full-Backup mit diesem FileSet gefunden.", Modifier.padding(16.dp)) }
            }
        } else {
            Text(
                "${job.client} · Job #${job.id} · ${vm.path.drop(1).joinToString("") { it.name }.ifEmpty { "/" }}",
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall,
            )
            LoadView(vm.listing) { c ->
                TextList {
                    items(c.dirs.size) { i ->
                        val d = c.dirs[i]
                        ListItem(headlineContent = { Text(d.name, fontWeight = FontWeight.SemiBold) }, supportingContent = { Text("Ordner") }, modifier = Modifier.clickable { vm.open(d) })
                        HorizontalDivider()
                    }
                    items(c.files.size) { i ->
                        val f = c.files[i]
                        ListItem(headlineContent = { Text(f.name) }, supportingContent = { Text("${formatBytes(f.size)} · ${fileDate(f.mtime)}") })
                        HorizontalDivider()
                    }
                    if (c.more) item { Text("Weitere Einträge nicht geladen. Für alles die Restore-Ansicht nutzen.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) }
                    if (c.dirs.isEmpty() && c.files.isEmpty()) item { Text("Leer.", Modifier.padding(16.dp)) }
                }
            }
        }
    }
}
