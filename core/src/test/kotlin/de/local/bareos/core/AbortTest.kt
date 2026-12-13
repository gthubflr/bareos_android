package de.local.bareos.core

import de.local.bareos.core.protocol.Connection
import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.DirectorSession
import kotlinx.coroutines.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.*

/** Netz weg waehrend eines langen Befehls: nicht bis zum Zeitlimit warten. */
class AbortTest {
    private val sent = CopyOnWriteArrayList<String>()
    private val started = CountDownLatch(1)

    private fun session() = DirectorSession {
        object : Connection {
            private val closed = CountDownLatch(1)
            override fun exec(command: String): String {
                sent += command
                if (!command.startsWith("restore")) return ""
                started.countDown()
                closed.await(30, TimeUnit.SECONDS) // wie ein Lesen auf totem Netz
                throw BareosError.ConnectionLost()
            }
            override fun close() = closed.countDown()
        }
    }

    @Test fun abortEndsRunningChangeAtOnceWithoutRepeating() = runBlocking {
        val s = session()
        val result = async(Dispatchers.Default) { runCatching { s.mutate("restore x yes") } }
        started.await()
        s.abort()
        val error = withTimeout(5_000) { result.await() }.exceptionOrNull()
        assertTrue(error is BareosError.OutcomeUnknown, "$error")
        assertEquals(1, sent.count { it.startsWith("restore") })
    }
}
