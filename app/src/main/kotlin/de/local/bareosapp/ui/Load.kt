package de.local.bareosapp.ui

import de.local.bareos.core.session.BareosError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Data<T>(val value: T, val refreshing: Boolean = false, val error: BareosError? = null) : Load<T>
    data class Failed(val error: BareosError) : Load<Nothing>
}

/** Jede Ausnahme wird zu einer Meldung; nichts bringt die App zum Absturz. */
fun Throwable.asBareosError(): BareosError = this as? BareosError
    ?: if (this is IllegalArgumentException) BareosError.CommandFailed(message ?: "Ungueltige Eingabe")
    else BareosError.BadResponse("(${javaClass.simpleName})")

/** Laedt Daten; bei Fehlern bleiben die zuletzt geladenen sichtbar. */
class Loader<T>(private val scope: CoroutineScope, private val block: suspend () -> T) {
    private val _state = MutableStateFlow<Load<T>>(Load.Loading)
    val state: StateFlow<Load<T>> = _state
    private var job: Job? = null
    /** Zaehlt neue Abfragen; nachgeladene Seiten einer alten werden verworfen. */
    var generation = 0
        private set

    fun refresh() {
        if (job?.isActive == true) return
        val old = _state.value as? Load.Data<T>
        _state.value = old?.copy(refreshing = true) ?: Load.Loading
        job = scope.launch {
            _state.value = try {
                Load.Data(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val error = e.asBareosError()
                old?.copy(refreshing = false, error = error) ?: Load.Failed(error)
            }
        }
    }

    /** Daten ohne Neuladen ersetzen (z.B. naechste Seite angehaengt). */
    fun set(value: T, forGeneration: Int = generation) {
        if (forGeneration == generation) _state.value = Load.Data(value)
    }

    /** Neue Abfrage (z.B. anderer Filter): alte Daten verwerfen. */
    fun reload() {
        generation++
        job?.cancel()
        job = null
        _state.value = Load.Loading
        refresh()
    }
}

/** Nebenbei-Laden: Fehler schlucken, die Anzeige bleibt; der naechste Refresh meldet sie. */
fun CoroutineScope.launchSafe(onError: (BareosError) -> Unit = {}, block: suspend () -> Unit): Job = launch {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        onError(e.asBareosError())
    }
}

fun BareosError.userMessage(): String = when (this) {
    is BareosError.Unreachable -> "Server nicht erreichbar. Netz oder VPN prüfen, Adresse und Port (9101) kontrollieren."
    is BareosError.Timeout -> "Der Server antwortet nicht. Bitte erneut versuchen."
    is BareosError.TlsFailed -> "Verschlüsselte Verbindung fehlgeschlagen. Ist das wirklich der Director-Port?"
    is BareosError.AuthFailed -> "Anmeldung abgelehnt. Console-Name und Passwort prüfen."
    is BareosError.ClientCertRequired ->
        "Der Director trennt direkt nach dem Verschlüsseln. Meist verlangt er ein Client-Zertifikat: in den Servereinstellungen bei Anmeldung „Zertifikat“ wählen."
    is BareosError.CertRejected ->
        "Der Director hat das Client-Zertifikat abgelehnt. Steht dessen Name (CN) in TLS Allowed CN der Director-Ressource? $detail"
    is BareosError.ServerCertUntrusted -> message.orEmpty()
    is BareosError.PamRequired -> "Diese Console verlangt zusätzlich PAM-Benutzer und -Passwort."
    is BareosError.PamFailed -> "PAM-Anmeldung fehlgeschlagen."
    is BareosError.ConnectionLost -> "Verbindung verloren. Bitte erneut versuchen."
    is BareosError.AccessDenied -> "Keine Berechtigung für „$command“ (Console-Profil am Server)."
    is BareosError.CommandFailed -> detail
    is BareosError.BadResponse -> "Unerwartete Antwort vom Server."
    is BareosError.OutcomeUnknown ->
        "Verbindung brach während des Befehls ab. Ergebnis unbekannt: bitte erst in der Jobliste prüfen, bevor du es wiederholst."
}
