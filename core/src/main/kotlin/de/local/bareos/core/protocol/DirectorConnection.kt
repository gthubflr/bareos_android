package de.local.bareos.core.protocol

import de.local.bareos.core.session.AuthMode
import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.ServerConfig
import org.bouncycastle.tls.TlsClientProtocol
import org.bouncycastle.tls.TlsFatalAlertReceived
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/** Eine Verbindung: exec() sendet einen Befehl und liefert die vollstaendige Antwort. */
interface Connection : AutoCloseable {
    fun exec(command: String): String
    /** true, wenn der Director zuletzt nachgefragt hat (Unter-Prompt). */
    val awaitingInput: Boolean get() = false
    override fun close()
}

private const val SLOW_TIMEOUT_MS = 900_000
private val SLOW = listOf(".bvfs_", "restore ", "label ", "update slots", "import ", "export ", "move ", "mount ", "unmount ", "release ")

/** Dateibaum-Cache, Restore und Bandwechsler koennen Minuten ohne Antwort arbeiten. */
fun readTimeoutFor(command: String, normal: Int): Int =
    if (SLOW.any { command.startsWith(it) }) maxOf(normal, SLOW_TIMEOUT_MS) else normal

private const val RS = "\u001e"
private const val MAX_RESPONSE = 64 * 1024 * 1024

class DirectorConnection private constructor(
    private val socket: Socket,
    private val input: InputStream,
    private val output: OutputStream,
) : Connection {
    var directorInfo: String = ""
        private set
    /** Wie diese Verbindung gesichert ist (fuer "Verbindung testen"). */
    var security: String = "Verschlüsselt mit Passwort (TLS-PSK)"
        private set
    private var readTimeoutMs = 60_000
    override var awaitingInput = false
        private set

    private fun send(text: String) = Wire.writeFrame(output, text.toByteArray())

    private fun recvText(): String {
        while (true) {
            val f = Wire.readFrame(input)
            if (f is Frame.Data) return String(f.bytes).trimEnd('\u0000')
            if ((f as Frame.Signal).code == Signals.TERMINATE) throw BareosError.ConnectionLost()
        }
    }

    override fun exec(command: String): String = mapped {
        socket.soTimeout = readTimeoutFor(command, readTimeoutMs)
        send(command)
        val out = ByteArrayOutputStream()
        while (true) {
            when (val f = Wire.readFrame(input)) {
                is Frame.Data -> {
                    if (out.size() + f.bytes.size > MAX_RESPONSE) throw BareosError.BadResponse("(Antwort zu gross)")
                    out.write(f.bytes)
                }
                is Frame.Signal -> when (f.code) {
                    Signals.EOD, Signals.MAIN_PROMPT -> { awaitingInput = false; break }
                    Signals.SUB_PROMPT, Signals.SELECT_INPUT, Signals.TEXT_INPUT -> { awaitingInput = true; break }
                    Signals.TERMINATE -> throw BareosError.ConnectionLost()
                }
            }
        }
        out.toString(Charsets.UTF_8.name())
    }

    override fun close() {
        // Nur den Socket schliessen: blockiert nie, auch bei totem Netz.
        // shutdown weckt auch ein Lesen, das in der TLS-Schicht von Android haengt.
        runCatching { socket.shutdownInput() }
        runCatching { socket.shutdownOutput() }
        runCatching { socket.close() }
    }

    private inline fun <T> mapped(block: () -> T): T = try {
        block()
    } catch (e: SocketTimeoutException) {
        close(); throw BareosError.Timeout()
    } catch (e: BareosError) {
        close(); throw e
    } catch (e: IOException) {
        close(); throw BareosError.ConnectionLost()
    }

    private fun authenticate(cfg: ServerConfig) {
        val key = md5Hex(cfg.password).toByteArray()
        val name = cfg.console.replace(' ', '\u0001')
        // Director fordert uns heraus. Trennt er schon hier, hat er uns nach dem TLS-Aufbau abgewiesen.
        val challenge = try {
            send("Hello $name calling version 23.0.0\n")
            recvText().split(" ")
        } catch (e: IOException) {
            throw BareosError.ClientCertRequired()
        } catch (e: BareosError.ConnectionLost) {
            throw BareosError.ClientCertRequired()
        }
        if (challenge.size < 3 || challenge[0] != "auth") throw BareosError.AuthFailed()
        try {
            finishLogin(cfg, name, key, challenge[2])
        } catch (e: BareosError.ConnectionLost) {
            throw BareosError.AuthFailed()
        } catch (e: IOException) {
            throw BareosError.AuthFailed()
        }
    }

    private fun finishLogin(cfg: ServerConfig, name: String, key: ByteArray, theirs: String) {
        send(bareosBase64(hmacMd5(key, theirs.toByteArray()), compatible = false))
        if (recvText() != "1000 OK auth\n") throw BareosError.AuthFailed()

        // und wir den Director
        val own = "<${SecureRandom().nextInt(Int.MAX_VALUE)}.${System.currentTimeMillis() / 1000}@$name>"
        send("auth cram-md5 $own ssl=0\n")
        val answer = recvText()
        val digest = hmacMd5(key, own.toByteArray())
        if (answer != bareosBase64(digest, true) && answer != bareosBase64(digest, false)) {
            send("1999 Authorization failed.\n")
            throw BareosError.AuthFailed()
        }
        send("1000 OK auth\n")

        var (code, text) = response()
        if (code == 1001) {
            val user = cfg.pamUser
            if (user.isNullOrEmpty()) throw BareosError.PamRequired()
            try {
                send("4002$RS$user$RS${cfg.pamPassword.orEmpty()}")
                response().also { code = it.first; text = it.second }
            } catch (e: BareosError.ConnectionLost) {
                throw BareosError.PamFailed()
            } catch (e: BareosError.AuthFailed) {
                throw BareosError.PamFailed()
            }
            if (code != 1000) throw BareosError.PamFailed()
        }
        if (code != 1000) throw BareosError.AuthFailed()
        val info = response() // 1002
        directorInfo = "$text ${info.second}".trim()
    }

    private fun response(): Pair<Int, String> {
        val msg = recvText()
        val code = msg.take(4).toIntOrNull() ?: throw BareosError.AuthFailed()
        return code to msg.drop(5).trim()
    }

    companion object {
        /** Server, die TLS 1.3 mit Passwort ablehnen (gilt bis zum Neustart der App). */
        private val tls12Only = ConcurrentHashMap.newKeySet<String>()

        private fun server(cfg: ServerConfig) = "${cfg.host.trim()}:${cfg.port}"

        fun usesTls12(cfg: ServerConfig) = server(cfg) in tls12Only

        fun open(cfg: ServerConfig, connectTimeoutMs: Int = 10_000, readTimeoutMs: Int = 60_000): DirectorConnection {
            val t = Timeouts(connectTimeoutMs, readTimeoutMs)
            if (cfg.auth == AuthMode.PASSWORD) return withPassword(cfg, t)
            return try {
                withCertificate(cfg, t)
            } catch (e: BareosError) {
                // Netz weg oder Anmeldedaten falsch: ein anderer Weg hilft nicht.
                val pointless = e is BareosError.Unreachable || e is BareosError.Timeout || e is BareosError.AuthFailed ||
                    e is BareosError.PamRequired || e is BareosError.PamFailed
                if (cfg.auth != AuthMode.CERTIFICATE_OR_PASSWORD || pointless) throw e
                try {
                    withPassword(cfg, t).also {
                        it.security = "Verschlüsselt, nur Passwort. Das Zertifikat wurde nicht benutzt: ${e.message}"
                    }
                } catch (fallback: BareosError) {
                    throw e
                }
            }
        }

        private fun withCertificate(cfg: ServerConfig, t: Timeouts): DirectorConnection {
            val cert = cfg.cert ?: throw BareosError.CommandFailed("Es sind keine Zertifikatsdateien geladen.")
            return try {
                connect(cfg, t) { socket ->
                    val tls = certificateTls(socket, cfg.host.trim(), cfg.port, cert)
                    Channel(tls.inputStream, tls.outputStream, "Verschlüsselt mit Zertifikat (${tls.session.protocol})")
                }
            } catch (e: BareosError.ClientCertRequired) {
                // Abweisung direkt nach dem Handshake: Name des Client-Zertifikats nicht erlaubt.
                throw BareosError.CertRejected()
            } catch (e: IllegalArgumentException) {
                throw BareosError.CommandFailed(e.message ?: "Zertifikatsdatei unbrauchbar")
            }
        }

        private fun withPassword(cfg: ServerConfig, t: Timeouts): DirectorConnection {
            if (!usesTls12(cfg)) {
                try {
                    return psk(cfg, t, tls13 = true)
                } catch (e: HandshakeRefused) {
                    // Director 23/25 mit "TLS Verify Peer = yes" bricht TLS 1.3 mit Passwort immer ab
                    // ("session id context uninitialized"). Mit TLS 1.2 klappt es.
                }
            }
            return try {
                psk(cfg, t, tls13 = false).also { tls12Only.add(server(cfg)) }
            } catch (e: HandshakeRefused) {
                throw BareosError.AuthFailed()
            } catch (e: BareosError.TlsFailed) {
                // Ein Server, der schon TLS 1.3 ablehnte, bricht hier bei unbekannter Console einfach ab.
                throw if (usesTls12(cfg)) e else BareosError.AuthFailed()
            }
        }

        private fun psk(cfg: ServerConfig, t: Timeouts, tls13: Boolean) = connect(cfg, t) { socket ->
            val tls = TlsClientProtocol(socket.getInputStream(), socket.getOutputStream())
            try {
                tls.connect(PskTlsClient("R_CONSOLE$RS${cfg.console}".toByteArray(), md5Hex(cfg.password).toByteArray(), tls13))
            } catch (e: SocketTimeoutException) {
                throw BareosError.Timeout()
            } catch (e: TlsFatalAlertReceived) {
                // Console unbekannt, Kennwort falsch oder Server mag diese TLS-Version nicht.
                throw HandshakeRefused()
            } catch (e: IOException) {
                throw BareosError.TlsFailed(e.message.orEmpty())
            }
            Channel(tls.inputStream, tls.outputStream, null)
        }

        /** TCP verbinden, verschluesseln lassen, anmelden. */
        private fun connect(cfg: ServerConfig, t: Timeouts, secure: (Socket) -> Channel): DirectorConnection {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(cfg.host.trim(), cfg.port), t.connectMs)
            } catch (e: Exception) {
                socket.close()
                throw BareosError.Unreachable("(${e.javaClass.simpleName})")
            }
            try {
                socket.soTimeout = t.readMs
                socket.keepAlive = true
                val channel = secure(socket)
                val c = DirectorConnection(socket, channel.input, channel.output)
                c.readTimeoutMs = t.readMs
                channel.security?.let { c.security = it }
                c.mapped { c.authenticate(cfg) }
                c.exec("autodisplay off")
                return c
            } catch (e: Throwable) {
                runCatching { socket.close() }
                throw when (e) {
                    is BareosError, is HandshakeRefused, is IllegalArgumentException -> e
                    is SocketTimeoutException -> BareosError.Timeout()
                    is IOException -> BareosError.ConnectionLost()
                    else -> BareosError.TlsFailed(e.javaClass.simpleName)
                }
            }
        }
    }
}

private class Timeouts(val connectMs: Int, val readMs: Int)
private class Channel(val input: InputStream, val output: OutputStream, val security: String?)

private class HandshakeRefused : Exception()
