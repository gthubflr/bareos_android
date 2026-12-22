package de.local.bareos.core

import de.local.bareos.core.api.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class FileSearchIT {
    @Test fun searchAndDetail(): Unit = runBlocking {
        if (itVersion == null) return@runBlocking println("uebersprungen")
        val session = itSession()
        val files = FilesApi(session)
        val job = RestoreApi(session).backups("bareos-fd").first { it.files > 0 }
        val hits = files.search(job.id, FileMatcher("f00?1"), 100)
        assertTrue(hits.isNotEmpty(), "keine Treffer")
        assertTrue(hits.all { it.name.matches(Regex("f00.1")) })
        assertTrue(files.search(job.id, FileMatcher("*"), 5).size == 5)
        assertTrue(files.search(job.id, FileMatcher("gibt-es-nicht"), 5).isEmpty())
        val d = files.detail(hits.first())
        assertNotNull(d)
        assertEquals(job.id, d.jobId)
        assertTrue(d.fileId > 0 && d.pathId > 0)
        // Der gefundene Treffer laesst sich genau so restoren
        val restore = RestoreApi(session)
        val ids = restore.jobIds(job.id)
        val targets = restore.targets()
        val newJob = restore.restore(RestoreRequest(ids, listOf(d.fileId), emptyList(), "bareos-fd", "bareos-fd",
            targets.restoreJobs.first(), "/tmp/bareos-restores/", "never"))
        assertTrue(newJob > 0)
    }

    @Test fun filesetConfig(): Unit = runBlocking {
        if (itVersion == null) return@runBlocking println("uebersprungen")
        val api = ResourcesApi(itSession())
        val names = api.filesetNames()
        assertTrue(names.isNotEmpty())
        val c = api.filesetConfig(names.first { it == "SelfTest" })
        assertTrue(c.includedPaths.isNotEmpty(), c.raw)
    }

    @Test fun latestFullPerFileset(): Unit = runBlocking {
        if (itVersion == null) return@runBlocking println("uebersprungen")
        val jobs = RestoreApi(itSession()).latestFullByFileset("TestData")
        assertEquals(1, jobs.size)
        assertEquals("F", jobs.single().level)
        assertTrue(RestoreApi(itSession()).latestFullByFileset("gibt-es-nicht").isEmpty())
    }
}
