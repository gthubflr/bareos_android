package de.local.bareos.core

import de.local.bareos.core.api.*
import de.local.bareos.core.protocol.DirectorConnection
import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.*

fun itSession(console: String = "admin") = DirectorSession { DirectorConnection.open(itConfig(console)) }

class ApiIT {
    private fun live(block: suspend () -> Unit): Unit = runBlocking {
        if (itVersion != null) block() else println("uebersprungen (BAREOS_IT)")
    }
    /** Dateisystem des laufenden Testcontainers. */
    private val root get() = File("/var/lib/machines/bareos-test-$itVersion")

    private suspend fun JobsApi.await(id: Long): Job {
        repeat(240) {
            val j = job(id)
            if (j != null && j.status in "TWEfA") return j
            delay(500)
        }
        fail("Job $id wird nicht fertig")
    }

    @Test fun listsDetailsLogAndTotals() = live {
        val api = JobsApi(itSession())
        val jobs = api.jobs(JobFilter(days = null))
        assertTrue(jobs.size >= 3)
        assertTrue(jobs.first().id > jobs.last().id)
        assertEquals("backup-bareos-fd", api.job(1)!!.name)
        assertTrue(api.log(1).isNotEmpty())
        assertEquals(2, api.log(1, limit = 2).size)
        assertTrue(api.totals().jobs >= 3)
        assertTrue(api.lastPerJob().isNotEmpty())
        api.running()
        assertTrue(api.jobs(JobFilter(status = 'T', name = "Job mit Leerzeichen", client = "bareos-fd")).all { it.name == "Job mit Leerzeichen" })
    }

    @Test fun runCancelRerun() = live {
        val api = JobsApi(itSession())
        val options = api.runOptions()
        assertContains(options.jobs, "Job mit Leerzeichen")
        assertContains(options.clients, "bareos-fd")
        assertEquals("bareos-fd", api.defaults("Job mit Leerzeichen").client)
        val id = api.run(RunRequest("Job mit Leerzeichen", level = "Full"))
        assertEquals('T', api.await(id).status)
        val slow = api.run(RunRequest("slow-job"))
        assertTrue(api.running().any { it.id == slow })
        api.cancel(slow)
        assertEquals('A', api.await(slow).status)
        assertNotNull(api.rerun(id))
        assertFailsWith<BareosError.CommandFailed> { api.cancel(999999) }
    }

    @Test fun restoreFileAndDirectory() = live {
        val s = itSession()
        val restore = RestoreApi(s)
        val jobs = JobsApi(s)
        val backups = restore.backups("bareos-fd")
        val newest = backups.first()
        val ids = restore.jobIds(newest.id)
        var pathId = restore.dirs(ids, null).entries.first { it.name == "/" }.pathId
        for (part in listOf("srv/", "testdata/")) pathId = restore.dirs(ids, pathId).entries.first { it.name == part }.pathId
        val sub = restore.dirs(ids, pathId).entries.first { it.name == "Ordner mit Leerzeichen/" }
        val file = restore.files(ids, sub.pathId).entries.single()
        assertEquals("Datei ä \"quote\".txt", file.name)
        assertTrue(restore.versions("bareos-fd", sub.pathId, file.name).isNotEmpty())
        val many = restore.dirs(ids, pathId).entries.first { it.name == "viele/" }
        assertTrue(restore.files(ids, many.pathId, limit = 200).hasMore)

        // nicht /tmp: das ist im laufenden Container ein tmpfs
        val target = "/srv/restores/it ${System.nanoTime()}"
        val targets = restore.targets()
        assertContains(targets.restoreJobs, "RestoreFiles")
        val id = restore.restore(RestoreRequest(ids, listOf(file.fileId), emptyList(), "bareos-fd", "bareos-fd", "RestoreFiles", target, "never"))
        assertEquals('T', jobs.await(id).status)
        val rel = "srv/testdata/Ordner mit Leerzeichen/Datei ä \"quote\".txt"
        assertEquals(File(root, rel).readText(), File(root, "${target.drop(1)}/$rel").readText())

        val id2 = restore.restore(RestoreRequest(ids, emptyList(), listOf(many.pathId), "bareos-fd", "bareos-fd", "RestoreFiles", "$target-dir", "never"))
        assertEquals('T', jobs.await(id2).status)
        assertEquals(1500, File(root, "${target.drop(1)}-dir/srv/testdata/viele").list()!!.size)
    }

    @Test fun hostileTargetPathStaysAnArgument() = live {
        val s = itSession()
        val restore = RestoreApi(s)
        val ids = restore.jobIds(restore.backups("bareos-fd").first().id)
        var pathId = restore.dirs(ids, null).entries.first { it.name == "/" }.pathId
        for (part in listOf("srv/", "testdata/")) pathId = restore.dirs(ids, pathId).entries.first { it.name == part }.pathId
        val file = restore.files(ids, pathId).entries.first { it.name == "a;b.txt" }
        val jobs = JobsApi(s)
        val before = jobs.jobs(JobFilter(days = null)).size
        val target = "/srv/restores/a\" ; run job=slow-job yes ${System.nanoTime()}"
        val id = restore.restore(RestoreRequest(ids, listOf(file.fileId), emptyList(), "bareos-fd", "bareos-fd", "RestoreFiles", target, "never"))
        jobs.await(id)
        assertEquals(before + 1, jobs.jobs(JobFilter(days = null)).size)
    }

    @Test fun limitedConsole() = live {
        val api = JobsApi(itSession("limited"))
        assertTrue(api.jobs(JobFilter(days = null)).isNotEmpty())
        assertFailsWith<BareosError.AccessDenied> { api.run(RunRequest("slow-job")) }
        assertTrue(api.jobs(JobFilter(days = null)).isNotEmpty())
    }
}
