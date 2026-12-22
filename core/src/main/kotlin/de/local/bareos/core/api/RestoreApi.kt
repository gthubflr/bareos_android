package de.local.bareos.core.api

import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession
import kotlinx.serialization.json.JsonObject
import kotlin.random.Random

private val ID_LIST = Regex("""\d+(,\d+)*""")
val REPLACE_MODES = listOf("never", "ifnewer", "ifolder", "always")
const val PLUGIN_RULE = "Plugin-Optionen duerfen keine Leerzeichen, Anfuehrungszeichen oder \\ enthalten"

/** Der Director uebernimmt sie ungequotet in seinen run-Befehl. */
fun validPluginOptions(value: String) = value.none { it.isWhitespace() || it == '"' || it == '\\' }

class RestoreApi(private val session: DirectorSession) {

    suspend fun backups(client: String): List<Job> =
        session.query("llist backups client=${quote(client)}").list("backups")
            .map { it.toJob() }.sortedByDescending { it.id }

    /** Je Client das neueste Full-Backup mit diesem FileSet (nur lesend, aus dem Katalog). */
    suspend fun latestFullByFileset(fileset: String): List<Job> {
        val result = ArrayList<Job>()
        for (client in session.query(".clients").names("clients")) {
            val jobs = try {
                session.query("llist backups client=${quote(client)} fileset=${quote(fileset)} level=Full").list("backups").map { it.toJob() }
            } catch (e: BareosError.CommandFailed) {
                emptyList()
            }
            jobs.filter { it.status in "TW" && it.files > 0 }.maxByOrNull { it.id }?.let { result += it }
        }
        return result
    }

    /** Auf welchen Storages die Daten eines Jobs liegen (ueber seine Volumes). */
    suspend fun storagesByJob(): Map<Long, Set<String>> {
        val volumes = session.query("list volumes")
        val media = session.query("list jobmedia")
        return session.compute {
            // "list volumes" gruppiert nach Pool
            val storageOf = volumes.list("volumes").associate { it.text("volumename") to it.text("storage") }
            val result = HashMap<Long, MutableSet<String>>()
            for (entry in media.list("jobmedia")) {
                val storage = storageOf[entry.text("volumename")].orEmpty()
                if (storage.isNotEmpty()) result.getOrPut(entry.long("jobid")) { mutableSetOf() }.add(storage)
            }
            result
        }
    }

    /** Alle JobIds, die zum Stand dieses Backups gehoeren; baut den Dateibaum-Cache auf. */
    suspend fun jobIds(jobId: Long): String {
        val ids = session.query(".bvfs_get_jobids jobid=$jobId").list("jobids")
            .map { it.long("id") }.filter { it > 0 }.joinToString(",")
        if (ids.isEmpty()) throw BareosError.CommandFailed("Zu diesem Backup sind keine Dateien vorhanden")
        session.query(".bvfs_update jobid=$ids")
        return ids
    }

    suspend fun dirs(jobIds: String, pathId: Long?, limit: Int = 200, offset: Int = 0): Page<DirEntry> {
        require(ID_LIST.matches(jobIds))
        val where = if (pathId == null) "path=" else "pathid=$pathId"
        val raw = session.query(".bvfs_lsdirs jobid=$jobIds $where limit=$limit offset=$offset").list("directories")
        var entries = raw.toDirs()
        if (pathId == null && offset == 0) {
            // Windows-Laufwerke liegen unter "@"; auf anderen Systemen schlaegt das fehl.
            val drives = try {
                session.query(".bvfs_lsdirs jobid=$jobIds path=@ limit=$limit").list("directories").toDirs()
            } catch (e: BareosError.CommandFailed) {
                emptyList()
            }
            entries = (entries + drives).filterNot { it.name == "@" }.distinctBy { it.pathId }
        }
        return Page(entries, raw.size >= limit)
    }

    private fun List<JsonObject>.toDirs() = map { DirEntry(it.long("pathid"), it.long("fileid"), it.text("name")) }
        .filterNot { it.name == "." || it.name == ".." }

    suspend fun files(jobIds: String, pathId: Long, limit: Int = 200, offset: Int = 0): Page<FileEntry> {
        require(ID_LIST.matches(jobIds))
        val raw = session.query(".bvfs_lsfiles jobid=$jobIds pathid=$pathId limit=$limit offset=$offset").list("files")
        val entries = raw.map {
            val stat = it.obj("stat") ?: JsonObject(emptyMap())
            FileEntry(it.long("fileid"), it.long("pathid"), it.text("name"), stat.long("size"), stat.long("mtime"), it.long("jobid"))
        }
        return Page(entries, raw.size >= limit)
    }

    suspend fun versions(client: String, pathId: Long, name: String): List<FileVersion> =
        session.query(".bvfs_versions jobid=0 client=${quote(client)} pathid=$pathId fname=${quote(name)}").list("versions")
            .map {
                val stat = it.obj("stat") ?: JsonObject(emptyMap())
                FileVersion(it.long("fileid"), it.long("jobid"), stat.long("size"), stat.long("mtime"), it.text("volumename"))
            }.sortedByDescending { it.jobId }

    suspend fun targets() = RestoreTargets(
        clients = session.query(".clients").names("clients"),
        restoreJobs = session.query(".jobs type=R").names("jobs"),
    )

    /** Startet den Restore und liefert die JobId. Ablauf wie in der Weboberflaeche. */
    suspend fun restore(r: RestoreRequest): Long {
        require(ID_LIST.matches(r.jobIds))
        require(r.fileIds.isNotEmpty() || r.dirIds.isNotEmpty()) { "Nichts ausgewaehlt" }
        require(r.replace in REPLACE_MODES)
        require(r.pluginOptions == null || validPluginOptions(r.pluginOptions)) { PLUGIN_RULE }
        val table = "b2000" + Random.nextInt(1000, 1_000_000)
        val command = buildString {
            append("restore file=?$table")
            append(" client=").append(quote(r.client))
            append(" restoreclient=").append(quote(r.restoreClient))
            append(" restorejob=").append(quote(r.restoreJob))
            append(" where=").append(quote(r.where))
            append(" replace=").append(quote(r.replace))
            r.pluginOptions?.takeIf { it.isNotBlank() }?.let { append(" pluginoptions=").append(quote(it)) }
            append(" yes")
        }
        return session.exclusive {
            query(".bvfs_restore jobid=${r.jobIds} fileid=${r.fileIds.joinToString(",")} dirid=${r.dirIds.joinToString(",")} path=$table")
            try {
                mutateJson(command).newState("restore")
            } finally {
                runCatching { query(".bvfs_cleanup path=$table") }
            }
        }
    }
}
