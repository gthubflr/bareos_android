package de.local.bareos.core.api

import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession
import kotlinx.serialization.json.JsonObject

/** Laufende und wartende Zustaende. */
const val ACTIVE_STATUS = "C,R,F,S,m,M,s,j,c,d,t,p"

internal fun JsonObject.toJob() = Job(
    id = long("jobid"),
    name = text("name"),
    client = text("client"),
    type = text("type"),
    level = text("level"),
    status = str("jobstatus")?.firstOrNull() ?: '?',
    start = str("starttime")?.takeIf { it.isNotBlank() },
    duration = str("duration")?.takeIf { it.isNotBlank() },
    bytes = long("jobbytes"),
    files = long("jobfiles"),
    errors = long("joberrors").toInt(),
    pool = str("poolname"),
    fileset = str("fileset"),
    end = str("endtime"),
)

internal fun JsonObject.newState(command: String): Long =
    obj("run")?.long("jobid")?.takeIf { it > 0 }
        ?: throw BareosError.CommandFailed("Der Director hat keinen Job gestartet ($command)")

class JobsApi(private val session: DirectorSession) {

    /** Alle passenden Jobs, neueste zuerst. */
    suspend fun jobs(filter: JobFilter): List<Job> {
        val cmd = buildString {
            append(select(filter.name, filter.client))
            filter.status?.let { require(it.isLetter()); append(" jobstatus=").append(it) }
            filter.days?.let { append(" days=").append(it) }
        }
        val found = query(cmd)
        if (filter.days == null || filter.status != null) return found
        // Wartende Jobs haben noch keine Startzeit und fallen bei "days=" heraus.
        val active = running(filter.name, filter.client)
        return session.compute { (active + found).distinctBy { it.id }.sortedByDescending { it.id } }
    }

    private fun select(name: String?, client: String?) = buildString {
        append("list jobs")
        client?.let { append(" client=").append(quote(it)) }
        name?.let { append(" jobname=").append(quote(it)) }
    }

    private suspend fun query(cmd: String): List<Job> {
        val result = session.query(cmd)
        return session.compute { result.list("jobs").map { it.toJob() }.sortedByDescending { it.id } }
    }

    suspend fun job(id: Long): Job? = session.query("llist jobid=$id").list("jobs").firstOrNull()?.toJob()

    suspend fun log(jobId: Long, limit: Int = 500, offset: Int = 0): List<LogLine> =
        session.query("list joblog jobid=$jobId limit=$limit offset=$offset").list("joblog")
            .map { LogLine(it.text("time"), it.text("logtext").trimEnd()) }

    suspend fun running(name: String? = null, client: String? = null): List<Job> =
        query("${select(name, client)} jobstatus=$ACTIVE_STATUS")

    suspend fun lastPerJob(): List<Job> = query("llist jobs last current enabled")

    suspend fun totals(): Totals {
        val result = session.query("list jobtotals")
        val t = result.obj("jobtotals") ?: result.list("jobtotals").firstOrNull()
            ?: return Totals(0, 0, 0)
        return Totals(t.long("jobs"), t.long("bytes"), t.long("files"))
    }

    suspend fun runOptions(): RunOptions {
        val restoreJobs = session.query(".jobs type=R").names("jobs").toSet()
        return RunOptions(
            jobs = session.query(".jobs").names("jobs").filterNot { it in restoreJobs },
            clients = session.query(".clients").names("clients"),
            filesets = session.query(".filesets").names("filesets"),
            pools = session.query(".pools").names("pools"),
            storages = session.query(".storage").names("storages"),
        )
    }

    suspend fun defaults(job: String): RunDefaults {
        val d = session.query(".defaults job=${quote(job)}").obj("defaults") ?: JsonObject(emptyMap())
        fun v(k: String) = d.str(k)?.takeIf { it.isNotBlank() }
        return RunDefaults(v("client"), v("level"), v("fileset"), v("pool"), v("storage"), v("type"))
    }

    /** Liefert die neue JobId. */
    suspend fun run(r: RunRequest): Long {
        val cmd = buildString {
            append("run job=").append(quote(r.job))
            fun arg(key: String, value: String?) { if (value != null) append(" $key=").append(quote(value)) }
            arg("client", r.client)
            arg("level", r.level)
            arg("fileset", r.fileset)
            arg("pool", r.pool)
            arg("storage", r.storage)
            r.priority?.let { append(" priority=").append(it) }
            arg("when", r.whenAt)
            append(" yes")
        }
        return session.mutateJson(cmd).newState(cmd)
    }

    suspend fun cancel(id: Long) {
        session.mutateJson("cancel jobid=$id yes")
    }

    suspend fun rerun(id: Long): Long? =
        session.mutateJson("rerun jobid=$id yes").obj("run")?.long("jobid")?.takeIf { it > 0 }
}
