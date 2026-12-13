package de.local.bareos.core

import de.local.bareos.core.protocol.Connection
import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession
import kotlinx.coroutines.*
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*

/** Ersatz fuer die Netzwerkverbindung: protokolliert Befehle, Antworten kommen aus 'answer'. */
class FakeConnection(private val answer: FakeConnection.(String) -> String) : Connection {
    val sent = CopyOnWriteArrayList<String>()
    @Volatile var closed = false
    @Volatile override var awaitingInput = false
    override fun exec(command: String): String {
        if (closed) throw BareosError.ConnectionLost()
        sent += command
        return answer(command)
    }
    override fun close() { closed = true }
}

class DirectorSessionTest {
    private val connections = mutableListOf<FakeConnection>()
    private fun session(answer: FakeConnection.(Int, String) -> String) = DirectorSession {
        val index = connections.size
        FakeConnection { cmd -> answer(index, cmd) }.also { connections += it }
    }
    private val ok = """{"jsonrpc":"2.0","id":null,"result":{"v":"1"}}"""
    private fun lost(): Nothing = throw BareosError.ConnectionLost()

    @Test fun readReconnectsOnceThenSucceeds() = runBlocking {
        val s = session { i, cmd -> if (cmd == "list x") { if (i == 0) lost() else ok } else "" }
        assertEquals("1", s.query("list x")["v"]!!.jsonPrimitive.content)
        assertEquals(2, connections.size)
        assertEquals(listOf(".api 2 compact=yes", "list x"), connections[1].sent.toList())
    }

    @Test fun readFailsTwiceThrowsConnectionLost() = runBlocking<Unit> {
        val s = session { _, cmd -> if (cmd == "list x") lost() else "" }
        assertFailsWith<BareosError.ConnectionLost> { s.query("list x") }
        assertEquals(2, connections.size)
    }

    @Test fun mutateIsSentExactlyOnceWhenLinkDiesAfterSend() = runBlocking {
        val s = session { _, cmd -> if (cmd.startsWith("run")) lost() else "" }
        assertFailsWith<BareosError.OutcomeUnknown> { s.mutate("run job=a yes") }
        assertEquals(1, connections.sumOf { c -> c.sent.count { it.startsWith("run") } })
    }

    @Test fun mutateReconnectsStaleLinkBeforeSending() = runBlocking {
        val s = session { _, cmd -> if (cmd.startsWith("run")) "Job queued. JobId=5" else "" }
        s.text("version")
        connections[0].closed = true // Netz inzwischen weg
        assertEquals("Job queued. JobId=5", s.mutate("run job=a yes"))
        assertEquals(1, connections.sumOf { c -> c.sent.count { it.startsWith("run") } })
        assertEquals(2, connections.size)
    }

    @Test fun cancelledCallDiscardsConnection() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val s = session { i, cmd ->
            if (cmd == "slow") { started.countDown(); release.await(); "alt" } else if (cmd == "version") "neu $i" else ""
        }
        val job = launch(Dispatchers.Default) { s.text("slow") }
        started.await()
        job.cancelAndJoin()
        assertTrue(connections[0].closed)
        release.countDown()
        assertEquals("neu 1", s.text("version"))
    }

    @Test fun invalidateForcesNewConnection() = runBlocking {
        val s = session { _, _ -> "" }
        s.text("version")
        s.invalidate()
        s.text("version")
        assertEquals(2, connections.size)
        assertTrue(connections[0].closed)
    }

    @Test fun jsonErrorBecomesCommandFailed() = runBlocking<Unit> {
        val s = session { _, cmd ->
            if (cmd.startsWith("list")) """{"jsonrpc":"2.0","error":{"code":1,"message":"failed","data":{"result":{},"messages":{"error":["Job nicht gefunden\n"]}}}}""" else ""
        }
        val e = assertFailsWith<BareosError.CommandFailed> { s.query("list joblog jobid=9") }
        assertEquals("Job nicht gefunden", e.detail)
    }

    @Test fun deniedCommandBecomesAccessDenied() = runBlocking<Unit> {
        val s = session { _, cmd -> if (cmd.startsWith("run")) "run: is an invalid command.\n" else "" }
        val e = assertFailsWith<BareosError.AccessDenied> { s.mutate("run job=a yes") }
        assertEquals("run", e.command)
    }

    @Test fun garbageJsonIsBadResponse() = runBlocking<Unit> {
        val s = session { _, cmd -> if (cmd == "list x") "kein json" else "" }
        assertFailsWith<BareosError.BadResponse> { s.query("list x") }
    }

    /** Sonst wuerde der naechste Befehl als Antwort auf die Rueckfrage gelesen. */
    @Test fun unexpectedPromptIsCancelled() = runBlocking {
        val s = session { _, cmd ->
            awaitingInput = cmd.startsWith("run")
            if (cmd.startsWith("run")) "Select Job resource:" else ""
        }
        assertFailsWith<BareosError.CommandFailed> { s.mutate("run yes") }
        assertEquals(".", connections[0].sent.last())
    }

    @Test fun consoleKeepsPromptOpenAndNeverAnswersOnNewConnection() = runBlocking<Unit> {
        val s = session { _, cmd ->
            awaitingInput = cmd == "run"
            "Select:"
        }
        assertTrue(s.console("run").awaitingInput)
        connections[0].closed = true
        assertFailsWith<BareosError.ConnectionLost> { s.console("1") }
        assertEquals(1, connections.size)
    }
}
