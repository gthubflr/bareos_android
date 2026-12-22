package de.local.bareosapp.ui.restore

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.local.bareos.core.api.*
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.*
import de.local.bareosapp.ui.search.FileSearcher
import kotlinx.coroutines.Job as CoroutineJob

/** Ausgewaehlte Dateien (Schluessel "pathId/Name" -> FileId der gewaehlten Version) und Ordner. */
data class Selection(
    private val files: Map<String, Long> = emptyMap(),
    private val dirs: Set<Long> = emptySet(),
) {
    val fileIds get() = files.values.toList()
    val dirIds get() = dirs.toList()
    val isEmpty get() = files.isEmpty() && dirs.isEmpty()
    val summary get() = "${files.size} Dateien, ${dirs.size} Ordner"

    fun hasFile(key: String) = key in files
    fun fileId(key: String) = files[key]
    fun hasDir(pathId: Long) = pathId in dirs
    fun toggleFile(key: String, fileId: Long) = copy(files = if (key in files) files - key else files + (key to fileId))
    fun chooseVersion(key: String, fileId: Long) = copy(files = files + (key to fileId))
    fun toggleDir(pathId: Long) = copy(dirs = if (pathId in dirs) dirs - pathId else dirs + pathId)
}

enum class Step(val title: String) { CLIENT("Client wählen"), BACKUP("Backup-Stand"), FILES("Dateien wählen"), TARGET("Ziel"), }

data class Folder(val pathId: Long?, val name: String)
data class Listing(
    val dirs: List<DirEntry> = emptyList(),
    val files: List<FileEntry> = emptyList(),
    val moreDirs: Boolean = false,
    val moreFiles: Boolean = false,
    val dirOffset: Int = 0,
    val fileOffset: Int = 0,
)

private const val PAGE = 200

class RestoreViewModel : ViewModel() {
    var step by mutableStateOf(Step.CLIENT)
        private set
    var client by mutableStateOf("")
        private set
    var backup by mutableStateOf<Job?>(null)
        private set
    private var jobIds = ""
    var filter by mutableStateOf(BackupFilter())
    var storages by mutableStateOf<Map<Long, Set<String>>?>(null)
        private set
    var storageError by mutableStateOf<String?>(null)
        private set
    private var storageJob: CoroutineJob? = null

    /** Fuer den Storage-Filter; die Backup-Liste wartet nicht darauf. */
    fun loadStorages() {
        if (storages != null || storageJob?.isActive == true) return
        storageError = null
        storageJob = viewModelScope.launchSafe({ storageError = it.userMessage() }) {
            storages = AppGraph.restore().storagesByJob()
        }
    }
    val searcher = FileSearcher(viewModelScope)
    var query by mutableStateOf("")
    var searchActive by mutableStateOf(false)
        private set
    private val resolved = mutableStateMapOf<FileHit, FileDetail>()

    fun runSearch() {
        if (query.isBlank()) return
        searchActive = true
        searcher.clear()
        viewModelScope.launchSafe({ error = it.userMessage() }) {
            if (jobIds.isEmpty()) jobIds = AppGraph.restore().jobIds(backup!!.id)
            searcher.start(jobIds.split(',').mapNotNull { it.toLongOrNull() }.sortedDescending(), query)
        }
    }

    fun closeSearch() {
        searcher.clear(); searchActive = false; query = ""
    }

    fun detailOf(hit: FileHit) = resolved[hit]
    fun hitChecked(hit: FileHit) = resolved[hit]?.let { selection.fileId("${it.pathId}/${hit.name}") == it.fileId } == true

    /** Treffer an-/abwaehlen. Beim ersten Mal holt die App FileId und Pfad aus dem Katalog. */
    fun toggleHit(hit: FileHit) {
        val known = resolved[hit]
        if (known != null) { applyHit(hit, known); return }
        viewModelScope.launchSafe({ error = it.userMessage() }) {
            val d = AppGraph.files().detail(hit) ?: throw de.local.bareos.core.session.BareosError.CommandFailed("Datei im Katalog nicht gefunden")
            resolved[hit] = d
            applyHit(hit, d)
        }
    }

    private fun applyHit(hit: FileHit, d: FileDetail) {
        val key = "${d.pathId}/${hit.name}"
        selection = if (hitChecked(hit)) selection.toggleFile(key, d.fileId) else selection.chooseVersion(key, d.fileId)
    }

    var path by mutableStateOf(listOf(Folder(null, "/")))
        private set
    var selection by mutableStateOf(Selection())

    var restoreClient by mutableStateOf("")
    var restoreJob by mutableStateOf<String?>(null)
    var where by mutableStateOf("/tmp/bareos-restores/")
    var replace by mutableStateOf("never")
    var pluginOptions by mutableStateOf("")

    var versions by mutableStateOf<Pair<String, List<FileVersion>>?>(null)
    var error by mutableStateOf<String?>(null)
    var loadingMore by mutableStateOf(false)
        private set

    val runner = ActionRunner(viewModelScope)
    val targets = Loader(viewModelScope) {
        AppGraph.restore().targets().also { t -> if (restoreJob == null) restoreJob = t.restoreJobs.firstOrNull() }
    }
    val backups = Loader(viewModelScope) { AppGraph.restore().backups(client) }
    val listing = Loader(viewModelScope) {
        if (jobIds.isEmpty()) jobIds = AppGraph.restore().jobIds(backup!!.id)
        loadPage(path.last(), Listing(), dirs = true, files = true)
    }

    private suspend fun loadPage(folder: Folder, old: Listing, dirs: Boolean, files: Boolean): Listing {
        val api = AppGraph.restore()
        var result = old
        if (dirs) api.dirs(jobIds, folder.pathId, PAGE, old.dirOffset).let {
            result = result.copy(dirs = old.dirs + it.entries, moreDirs = it.hasMore, dirOffset = old.dirOffset + PAGE)
        }
        if (files && folder.pathId != null) api.files(jobIds, folder.pathId, PAGE, old.fileOffset).let {
            result = result.copy(files = old.files + it.entries, moreFiles = it.hasMore, fileOffset = old.fileOffset + PAGE)
        }
        return result
    }

    fun selectClient(name: String) {
        if (client != name) filter = BackupFilter()
        storageJob?.cancel()
        storages = null
        client = name
        restoreClient = name
        backup = null
        step = Step.BACKUP
        backups.reload()
    }

    fun selectBackup(job: Job) {
        backup = job
        jobIds = ""
        selection = Selection()
        resolved.clear()
        closeSearch()
        path = listOf(Folder(null, "/"))
        step = Step.FILES
        listing.reload()
    }

    fun open(dir: DirEntry) {
        path = path + Folder(dir.pathId, dir.name)
        listing.reload()
    }

    private var more: CoroutineJob? = null

    fun loadMore() {
        if (more?.isActive == true) return
        val folder = path.last()
        val current = (listing.state.value as? Load.Data)?.value ?: return
        val generation = listing.generation
        loadingMore = true
        more = viewModelScope.launchSafe({ error = it.userMessage(); loadingMore = false }) {
            val next = loadPage(folder, current, current.moreDirs, current.moreFiles)
            listing.set(next, generation)
            loadingMore = false
        }
    }

    fun showVersions(file: FileEntry) {
        viewModelScope.launchSafe({ error = it.userMessage() }) {
            val key = "${file.pathId}/${file.name}"
            versions = key to AppGraph.restore().versions(client, file.pathId, file.name)
        }
    }

    fun toTarget() {
        if (selection.isEmpty) return
        step = Step.TARGET
        targets.refresh()
    }

    /** false: bereits am Anfang. */
    fun back(): Boolean {
        error = null
        when {
            step == Step.FILES && searchActive -> closeSearch()
            step == Step.FILES && path.size > 1 -> { path = path.dropLast(1); listing.reload() }
            step == Step.FILES -> step = Step.BACKUP
            step == Step.TARGET -> step = Step.FILES
            step == Step.BACKUP -> step = Step.CLIENT
            else -> return false
        }
        return true
    }

    val canStart get() = !selection.isEmpty && restoreJob != null && restoreClient.isNotBlank() && where.isNotBlank()

    fun request() = RestoreRequest(
        jobIds, selection.fileIds, selection.dirIds, client, restoreClient, restoreJob!!, where.trim(), replace,
        pluginOptions.trim().ifEmpty { null },
    )

    fun start() {
        val request = request()
        runner.start { "Restore als Job #${AppGraph.restore().restore(request)} gestartet." }
    }

    fun reset() {
        step = Step.CLIENT
        selection = Selection()
    }
}
