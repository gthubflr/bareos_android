package de.local.bareos.core.session

import de.local.bareos.core.protocol.Connection
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

data class ConsoleReply(val text: String, val awaitingInput: Boolean)

private const val API_TEXT = ".api 0"
private const val API_JSON = ".api 2 compact=yes"
private val DENIED = Regex("""^\s*(\S+): is an invalid command""", RegexOption.MULTILINE)

/**
 * Eine Sitzung zum Director. Lesende Befehle verbinden bei Abbruch genau einmal neu,
 * veraendernde Befehle werden nie wiederholt.
 */
class DirectorSession(
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val connect: () -> Connection,
) {
    private val mutex = Mutex()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var connection: Connection? = null
    @Volatile private var stale = false
    private var api: String? = null
    private var prompting = false

    /** Nach Netzwechsel oder Pause: beim naechsten Befehl neu verbinden. */
    fun invalidate() {
        stale = true
        if (mutex.tryLock()) {
            try { if (!prompting) drop() } finally { mutex.unlock() }
        }
    }

    /** Netz gewechselt oder weg: auch einen laufenden Befehl sofort beenden. */
    fun abort() {
        connection?.close()
        invalidate()
    }

    fun close() = drop()

    suspend fun query(command: String): JsonObject = mutex.withLock {
        val raw = read(API_JSON, command)
        parse(command, raw)
    }

    /** Rechenarbeit (grosse Antworten) gehoert nicht auf den UI-Thread. */
    suspend fun <T> compute(block: () -> T): T = withContext(worker) { block() }

    suspend fun text(command: String): String = mutex.withLock { check(command, read(API_TEXT, command)) }

    suspend fun mutate(command: String): String = exclusive { mutate(command) }

    /** Veraendernder Befehl mit JSON-Antwort. */
    suspend fun mutateJson(command: String): JsonObject = exclusive { mutateJson(command) }

    /** Mehrere Befehle ungestoert nacheinander (Restore). Laeuft immer zu Ende. */
    suspend fun <T> exclusive(block: suspend Exclusive.() -> T): T = mutex.withLock {
        withContext(NonCancellable) { Exclusive().block() }
    }

    inner class Exclusive internal constructor() {
        suspend fun text(command: String): String = check(command, read(API_TEXT, command))
        suspend fun query(command: String): JsonObject = parse(command, read(API_JSON, command))

        suspend fun mutate(command: String): String = check(command, change(API_TEXT, command))

        suspend fun mutateJson(command: String): JsonObject {
            val raw = change(API_JSON, command)
            return try {
                parse(command, raw)
            } catch (e: BareosError.BadResponse) {
                throw BareosError.OutcomeUnknown(command)
            }
        }

        private suspend fun change(mode: String, command: String): String {
            // Vorher pruefen, ob die Verbindung lebt. Das darf neu verbinden.
            read(null, mode)
            api = mode
            return try {
                send(command)
            } catch (e: BareosError.ConnectionLost) {
                drop(); throw BareosError.OutcomeUnknown(command)
            } catch (e: BareosError.Timeout) {
                drop(); throw BareosError.OutcomeUnknown(command)
            } catch (e: BareosError.BadResponse) {
                drop(); throw BareosError.OutcomeUnknown(command)
            }
        }
    }

    /** Freie Konsole: Rueckfragen bleiben offen. Braucht eine eigene Sitzung. */
    suspend fun console(line: String): ConsoleReply = mutex.withLock {
        if (prompting) {
            val c = connection
            try {
                if (c == null) throw BareosError.ConnectionLost()
                val answer = blocking { c.exec(line) }
                prompting = c.awaitingInput
                ConsoleReply(answer, prompting)
            } catch (e: BareosError) {
                prompting = false; drop(); throw e
            }
        } else {
            read(null, API_TEXT)
            api = API_TEXT
            val answer = try { send(line) } catch (e: BareosError.ConnectionLost) {
                drop(); throw BareosError.OutcomeUnknown(line)
            } catch (e: BareosError.Timeout) {
                drop(); throw BareosError.OutcomeUnknown(line)
            }
            prompting = connection?.awaitingInput == true
            ConsoleReply(answer, prompting)
        }
    }

    private suspend fun send(command: String): String {
        val c = connection ?: throw BareosError.ConnectionLost()
        return blocking { c.exec(command) }
    }

    /** Lesen mit einem Neuaufbau. mode == null: nur den Befehl senden. */
    private suspend fun read(mode: String?, command: String): String {
        var retried = false
        while (true) {
            try {
                if (stale) drop()
                val c = connection ?: open()
                return blocking {
                    if (mode != null && api != mode) { c.exec(mode); api = mode }
                    c.exec(command)
                }
            } catch (e: BareosError) {
                if (e !is BareosError.ConnectionLost && e !is BareosError.Timeout) throw e
                drop()
                if (retried) throw e
                retried = true
            }
        }
    }

    private suspend fun open(): Connection {
        stale = false
        api = null
        return blocking {
            val c = connect()
            connection = c
            c
        }
    }

    private fun drop() {
        val c = connection
        connection = null
        api = null
        stale = false
        c?.close()
    }

    /** Blockierende Netzaufrufe; Abbruch der Coroutine schliesst die Verbindung. */
    private suspend fun <T> blocking(block: () -> T): T = suspendCancellableCoroutine { cont ->
        ioScope.launch {
            val result = runCatching(block)
            if (cont.isActive) cont.resumeWith(result) else drop()
        }
        cont.invokeOnCancellation { drop() }
    }

    /** Rueckfragen ausserhalb der Konsole abbrechen, Ablehnungen erkennen. */
    private suspend fun check(command: String, answer: String): String {
        if (connection?.awaitingInput == true) {
            runCatching { send(".") }.onFailure { drop() }
            throw BareosError.CommandFailed(answer.trim())
        }
        DENIED.find(answer)?.let { throw BareosError.AccessDenied(it.groupValues[1]) }
        return answer
    }

    private suspend fun parse(command: String, raw: String): JsonObject {
        check(command, if (raw.trimStart().startsWith("{")) "" else raw)
        val root = try {
            compute { Json.parseToJsonElement(raw).jsonObject }
        } catch (e: Exception) {
            drop(); throw BareosError.BadResponse("($command)")
        }
        (root["error"] as? JsonObject)?.let { error ->
            val messages = ((error["data"] as? JsonObject)?.get("messages") as? JsonObject)
                ?.values?.filterIsInstance<JsonArray>()?.flatten()
                ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
                ?.joinToString("\n").orEmpty()
            DENIED.find(messages)?.let { throw BareosError.AccessDenied(it.groupValues[1]) }
            throw BareosError.CommandFailed(messages.ifBlank { (error["message"] as? JsonPrimitive)?.content ?: "Fehler" })
        }
        return root["result"] as? JsonObject ?: throw BareosError.BadResponse("($command)")
    }
}
