package de.local.bareos.core.api

data class Job(
    val id: Long,
    val name: String,
    val client: String,
    val type: String,
    val level: String,
    val status: Char,
    val start: String?,
    val duration: String?,
    val bytes: Long,
    val files: Long,
    val errors: Int,
    val pool: String? = null,
    val fileset: String? = null,
    val end: String? = null,
)

data class LogLine(val time: String, val text: String)
data class JobFilter(val status: Char? = null, val name: String? = null, val client: String? = null, val days: Int? = 7)
data class Totals(val jobs: Long, val bytes: Long, val files: Long)

data class RunOptions(
    val jobs: List<String>,
    val clients: List<String>,
    val filesets: List<String>,
    val pools: List<String>,
    val storages: List<String>,
)

data class RunDefaults(val client: String?, val level: String?, val fileset: String?, val pool: String?, val storage: String?, val type: String?)

data class RunRequest(
    val job: String,
    val client: String? = null,
    val level: String? = null,
    val fileset: String? = null,
    val pool: String? = null,
    val storage: String? = null,
    val priority: Int? = null,
    val whenAt: String? = null,
)

data class DirEntry(val pathId: Long, val fileId: Long, val name: String)
data class FileEntry(val fileId: Long, val pathId: Long, val name: String, val size: Long, val mtime: Long, val jobId: Long)
data class FileVersion(val fileId: Long, val jobId: Long, val size: Long, val mtime: Long, val volume: String)
data class Page<T>(val entries: List<T>, val hasMore: Boolean)
data class RestoreTargets(val clients: List<String>, val restoreJobs: List<String>)

data class RestoreRequest(
    val jobIds: String,
    val fileIds: List<Long>,
    val dirIds: List<Long>,
    val client: String,
    val restoreClient: String,
    val restoreJob: String,
    val where: String,
    val replace: String,
    val pluginOptions: String? = null,
)
