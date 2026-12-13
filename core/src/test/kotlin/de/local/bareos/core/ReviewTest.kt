package de.local.bareos.core

import de.local.bareos.core.api.*
import de.local.bareos.core.protocol.readTimeoutFor
import de.local.bareos.core.session.DirectorSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.test.*

class ReviewTest {
    private val log = mutableListOf<String>()

    /** Grosse Antworten duerfen nicht auf dem Oberflaechen-Thread ausgewertet werden. */
    @Test fun parsingAndMappingRunOnTheWorkerDispatcher() = runBlocking {
        val used = AtomicInteger()
        val worker = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                used.incrementAndGet()
                Dispatchers.Default.dispatch(context, block)
            }
        }
        val s = DirectorSession(worker) { FakeConnection { """{"result":{"jobs":[]}}""" } }
        s.query("list x")
        assertTrue(used.get() >= 1, "Auswertung")
        val before = used.get()
        JobsApi(s).jobs(JobFilter(days = null))
        assertTrue(used.get() >= before + 2, "Auswertung und Umwandlung")
    }

    @Test fun slowServerCommandsGetMoreTime() {
        for (c in listOf(".bvfs_update jobid=1", ".bvfs_restore jobid=1", "restore file=?b2 yes", "label storage=\"s\"",
            "update slots storage=\"s\"", "move storage=\"s\"", "mount storage=\"s\"", ".bvfs_get_jobids jobid=1")) {
            assertEquals(900_000, readTimeoutFor(c, 60_000), c)
        }
        assertEquals(60_000, readTimeoutFor("list jobs", 60_000))
        assertEquals(60_000, readTimeoutFor("version", 60_000))
    }

    /** Der Director setzt Plugin-Optionen ungequotet in seinen run-Befehl ein. */
    @Test fun pluginOptionsThatWouldSplitAreRejected() = runBlocking<Unit> {
        val s = DirectorSession { FakeConnection { cmd -> if (!cmd.startsWith(".api")) log += cmd; """{"result":{"run":{"jobid":"1"}}}""" } }
        val r = RestoreRequest("1", listOf(7), emptyList(), "c", "c", "R", "/tmp", "never")
        for (bad in listOf("a where=/etc", "a\"b", "a\\b")) {
            assertFailsWith<IllegalArgumentException>(bad) { RestoreApi(s).restore(r.copy(pluginOptions = bad)) }
        }
        assertTrue(log.isEmpty())
        RestoreApi(s).restore(r.copy(pluginOptions = "python:module_path=/x:module_name=y"))
    }
}
