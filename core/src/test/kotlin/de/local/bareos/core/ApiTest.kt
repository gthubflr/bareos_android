package de.local.bareos.core

import de.local.bareos.core.api.*
import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class ApiTest {
    private val log = mutableListOf<String>()
    private fun session(answer: (String) -> String) = DirectorSession {
        FakeConnection { cmd -> if (cmd.startsWith(".api")) "" else { log += cmd; answer(cmd) } }
    }
    private fun result(body: String) = """{"jsonrpc":"2.0","id":null,"result":$body}"""

    @Test fun quoting() {
        assertEquals("\"Job mit Leerzeichen ä\"", quote("Job mit Leerzeichen ä"))
        assertEquals("\"a\\\"; delete\"", quote("a\"; delete"))
        assertEquals("\"a\\\\b\"", quote("a\\b"))
        assertFailsWith<IllegalArgumentException> { quote("a\ncancel all") }
        assertFailsWith<IllegalArgumentException> { quote("a\u001eb") }
    }

    @Test fun jobsParsedTolerantAndNewestFirst() = runBlocking {
        val s = session { result("""{"jobs":[{"jobid":"1","name":"a","jobstatus":"T","jobbytes":"10","neu":"x"},{"jobid":2,"name":"b","jobbytes":20}]}""") }
        val jobs = JobsApi(s).jobs(JobFilter(status = 'T', name = "a b", client = "c", days = 7))
        assertEquals(listOf(2L, 1L), jobs.map { it.id })
        assertEquals(20L, jobs[0].bytes)
        assertEquals('?', jobs[0].status)
        assertEquals("list jobs client=\"c\" jobname=\"a b\" jobstatus=T days=7", log.single())
    }

    @Test fun runBuildsCommandAndReturnsJobId() = runBlocking {
        val s = session { result("""{"run":{"jobid":"5"}}""") }
        val id = JobsApi(s).run(RunRequest("my job", client = "c", level = "Full", priority = 5, whenAt = "2026-12-24 01:00:00"))
        assertEquals(5L, id)
        assertEquals("run job=\"my job\" client=\"c\" level=\"Full\" priority=5 when=\"2026-12-24 01:00:00\" yes", log.single())
    }

    @Test fun runWithoutJobIdIsAFailure() = runBlocking<Unit> {
        val s = session { result("{}") }
        assertFailsWith<BareosError.CommandFailed> { JobsApi(s).run(RunRequest("a")) }
    }

    @Test fun restoreSendsSelectionAndAlwaysCleansUp() = runBlocking {
        val s = session { cmd ->
            if (cmd.startsWith("restore")) """{"jsonrpc":"2.0","error":{"code":1,"message":"failed","data":{"messages":{"error":["nein"]}}}}"""
            else result("{}")
        }
        val r = RestoreRequest("1,2", listOf(7, 8), listOf(3), "c", "c2", "RestoreFiles", "/tmp/a\"b", "never")
        assertFailsWith<BareosError.CommandFailed> { RestoreApi(s).restore(r) }
        assertTrue(log[0].matches(Regex("""\.bvfs_restore jobid=1,2 fileid=7,8 dirid=3 path=b2000\d+""")), log[0])
        val table = log[0].substringAfter("path=")
        assertEquals("restore file=?$table client=\"c\" restoreclient=\"c2\" restorejob=\"RestoreFiles\" where=\"/tmp/a\\\"b\" replace=\"never\" yes", log[1])
        assertEquals(".bvfs_cleanup path=$table", log[2])
    }

    @Test fun restoreRejectsForeignJobIdsAndEmptySelection() = runBlocking<Unit> {
        val s = session { result("{}") }
        val ok = RestoreRequest("1", listOf(7), emptyList(), "c", "c", "R", "/tmp", "never")
        assertFailsWith<IllegalArgumentException> { RestoreApi(s).restore(ok.copy(jobIds = "1 yes")) }
        assertFailsWith<IllegalArgumentException> { RestoreApi(s).restore(ok.copy(fileIds = emptyList())) }
        assertFailsWith<IllegalArgumentException> { RestoreApi(s).restore(ok.copy(replace = "x y")) }
        assertTrue(log.isEmpty())
    }

    @Test fun directoryListingHidesDotEntriesButReportsMorePages() = runBlocking {
        val s = session { result("""{"directories":[{"pathid":3,"name":"."},{"pathid":4,"name":".."},{"pathid":2,"name":"sub/"}]}""") }
        val page = RestoreApi(s).dirs("1", pathId = 3, limit = 3, offset = 0)
        assertEquals(listOf("sub/"), page.entries.map { it.name })
        assertTrue(page.hasMore)
    }

    /** Bareos laesst wartende Jobs bei "days=" weg (noch keine Startzeit). */
    @Test fun waitingJobsStayVisibleWithDayFilter() = runBlocking {
        val s = session { cmd ->
            if ("jobstatus=" in cmd) result("""{"jobs":[{"jobid":"9","name":"neu","jobstatus":"C"},{"jobid":"3","name":"b","jobstatus":"R"}]}""")
            else result("""{"jobs":[{"jobid":"3","name":"b","jobstatus":"R"},{"jobid":"1","name":"a","jobstatus":"T"}]}""")
        }
        assertEquals(listOf(9L, 3L, 1L), JobsApi(s).jobs(JobFilter(client = "c", days = 7)).map { it.id })
        assertEquals("list jobs client=\"c\" jobstatus=$ACTIVE_STATUS", log[1])
        log.clear()
        JobsApi(s).running(name = "n", client = "c")
        assertEquals("list jobs client=\"c\" jobname=\"n\" jobstatus=$ACTIVE_STATUS", log.single())
    }

    @Test fun emptyStartTimeIsNoStartTime() = runBlocking {
        val s = session { result("""{"jobs":[{"jobid":"9","name":"neu","starttime":"","duration":"","jobstatus":"C"}]}""") }
        val job = JobsApi(s).running().single()
        assertNull(job.start); assertNull(job.duration)
    }
}
