package de.local.bareos.core

import de.local.bareos.core.protocol.DirectorConnection
import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.ServerConfig
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.*

val itVersion: String? = System.getenv("BAREOS_IT")?.takeIf { it.isNotBlank() }
fun itConfig(console: String = "admin", password: String = "secret") =
    ServerConfig("127.0.0.1", 9101, console, password)

class DirectorConnectionIT {
    private fun live(block: () -> Unit): Unit { if (itVersion != null) block() else println("uebersprungen (BAREOS_IT)") }

    @Test fun loginWithWebuiStyleConsole() = live {
        DirectorConnection.open(itConfig()).use {
            assertContains(it.exec("version"), "Version: $itVersion.")
            assertContains(it.directorInfo, itVersion!!)
        }
    }

    @Test fun loginWithTlsDefaultConsole() = live {
        DirectorConnection.open(itConfig("tls-admin")).use { assertContains(it.exec("version"), "Version: ") }
    }

    @Test fun answersStayInStepAcrossApiModeSwitches() = live {
        DirectorConnection.open(itConfig()).use {
            it.exec(".api 2 compact=yes")
            assertContains(it.exec("list jobtotals"), "\"result\"")
            it.exec(".api 0")
            assertContains(it.exec("version"), "Version: ")
            it.exec(".api 2 compact=yes")
            assertTrue(it.exec(".jobs").trimStart().startsWith("{"))
        }
    }

    @Test fun wrongPasswordIsAuthFailed() = live {
        assertFailsWith<BareosError.AuthFailed> { DirectorConnection.open(itConfig(password = "falsch")) }
    }

    @Test fun unknownConsoleIsAuthFailed() = live {
        assertFailsWith<BareosError.AuthFailed> { DirectorConnection.open(itConfig("gibtsnicht")) }
    }

    // PAM ist nur in den 23er-Paketen einkompiliert.
    @Test fun pamConsole() = live {
        if (itVersion != "23") { println("PAM nur gegen 23"); return@live }
        assertFailsWith<BareosError.PamRequired> { DirectorConnection.open(itConfig("pam-user")) }
        DirectorConnection.open(itConfig("pam-user").copy(pamUser = "pamtest", pamPassword = "x")).use {
            assertContains(it.exec("version"), "Version: ")
        }
        assertFailsWith<BareosError.PamFailed> {
            DirectorConnection.open(itConfig("pam-user").copy(pamUser = "niemand", pamPassword = "x"))
        }
    }

    @Test fun closedPortIsUnreachable() {
        val port = ServerSocket(0).use { it.localPort }
        assertFailsWith<BareosError.Unreachable> { DirectorConnection.open(itConfig().copy(port = port)) }
    }

    @Test fun peerWithoutTlsIsRejectedAndNeverSeesHello() {
        val server = ServerSocket(0)
        val received = StringBuilder()
        val t = thread {
            server.accept().use { s ->
                s.soTimeout = 3000
                s.getOutputStream().write("HTTP/1.1 400 Bad Request\r\n\r\n".toByteArray())
                runCatching {
                    val buf = ByteArray(4096)
                    while (true) { val n = s.getInputStream().read(buf); if (n < 0) break; received.append(String(buf, 0, n, Charsets.ISO_8859_1)) }
                }
            }
        }
        assertFailsWith<BareosError.TlsFailed> { DirectorConnection.open(itConfig().copy(port = server.localPort)) }
        t.join(5000); server.close()
        assertFalse(received.contains("Hello "))
    }

    @Test fun silentPeerTimesOut() {
        ServerSocket(0).use { server ->
            assertFailsWith<BareosError.Timeout> {
                DirectorConnection.open(itConfig().copy(port = server.localPort), readTimeoutMs = 500)
            }
        }
    }
}
