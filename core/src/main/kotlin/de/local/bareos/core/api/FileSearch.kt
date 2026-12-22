package de.local.bareos.core.api

import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession

/**
 * Suchmuster mit * und ? (ohne Unterscheidung von Gross- und Kleinschreibung).
 * Ohne Platzhalter gilt "enthaelt". Mit "/" im Muster wird der ganze Pfad geprueft, sonst nur der Dateiname.
 */
class FileMatcher(pattern: String) {
    private val text = pattern.trim()
    private val onPath = '/' in text
    private val regex: Regex? = if (text.isEmpty()) null else {
        val glob = if (text.any { it == '*' || it == '?' }) text else "*$text*"
        Regex(buildString { glob.forEach { append(when (it) { '*' -> ".*"; '?' -> "."; else -> Regex.escape(it.toString()) }) } },
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    }
    val isEmpty get() = regex == null

    fun matches(fullPath: String): Boolean {
        val r = regex ?: return true
        return r.matches(if (onPath) fullPath else fullPath.substringAfterLast('/'))
    }
}

/** Eine in einem Job gesicherte Datei. Verzeichnisse (Pfad endet auf "/") sind keine Treffer. */
data class FileHit(val path: String, val jobId: Long) {
    val name get() = path.substringAfterLast('/')
    val dir get() = path.substring(0, path.length - name.length)
}

data class FileDetail(val fileId: Long, val pathId: Long, val size: Long, val mtime: Long, val jobId: Long)

fun filterHits(paths: List<String>, jobId: Long, matcher: FileMatcher, limit: Int): List<FileHit> {
    val hits = ArrayList<FileHit>()
    for (path in paths) if (matcher.matches(path)) { hits += FileHit(path, jobId); if (hits.size >= limit) break }
    return hits
}

class FilesApi(private val session: DirectorSession) {

    /** Alle Dateien (ohne Verzeichnisse), die dieser Job gesichert hat. Bei riesigen Jobs bricht die Antwortgroesse ab. */
    suspend fun listAll(jobId: Long): List<String> {
        val answer = try {
            session.query("list files jobid=$jobId")
        } catch (e: BareosError.BadResponse) {
            throw BareosError.CommandFailed("Job $jobId hat zu viele Dateien fuer die Suche")
        }
        return session.compute {
            answer.list("filenames").mapNotNull { e -> e.text("filename").takeIf { it.isNotEmpty() && !it.endsWith("/") } }
        }
    }

    /** Treffer eines Jobs, hoechstens [limit]. */
    suspend fun search(jobId: Long, matcher: FileMatcher, limit: Int): List<FileHit> =
        listAll(jobId).let { all -> session.compute { filterHits(all, jobId, matcher, limit) } }

    /** Katalogdaten (FileId, Groesse, Datum) genau dieser Datei in genau diesem Job. */
    suspend fun detail(hit: FileHit): FileDetail? {
        var offset = 0
        val page = 500
        while (true) {
            val raw = session.query(".bvfs_lsfiles jobid=${hit.jobId} path=${quote(hit.dir)} limit=$page offset=$offset").list("files")
            raw.firstOrNull { it.text("name") == hit.name }?.let {
                val stat = it.obj("stat")
                return FileDetail(it.long("fileid"), it.long("pathid"), stat?.long("size") ?: 0, stat?.long("mtime") ?: 0, it.long("jobid"))
            }
            if (raw.size < page) return null
            offset += page
        }
    }
}
