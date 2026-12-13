package de.local.bareos.core.session

sealed class BareosError(message: String) : Exception(message) {
    class Unreachable(detail: String = "") : BareosError("Server nicht erreichbar $detail")
    class Timeout : BareosError("Zeitueberschreitung")
    class TlsFailed(detail: String = "") : BareosError("TLS fehlgeschlagen $detail")
    class AuthFailed : BareosError("Anmeldung abgelehnt")
    class ClientCertRequired : BareosError("Director verlangt ein Client-Zertifikat")
    class CertRejected(val detail: String = "") : BareosError("Client-Zertifikat abgelehnt $detail")
    class ServerCertUntrusted(detail: String) : BareosError(detail)
    class PamRequired : BareosError("PAM-Anmeldung erforderlich")
    class PamFailed : BareosError("PAM-Anmeldung fehlgeschlagen")
    class ConnectionLost : BareosError("Verbindung verloren")
    class AccessDenied(val command: String) : BareosError("Keine Berechtigung fuer $command")
    class CommandFailed(val detail: String) : BareosError(detail)
    class BadResponse(detail: String = "") : BareosError("Unerwartete Antwort $detail")
    class OutcomeUnknown(val command: String) : BareosError("Ergebnis unbekannt: $command")
}
