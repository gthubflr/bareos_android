package de.local.bareos.core.session

enum class AuthMode { PASSWORD, CERTIFICATE, CERTIFICATE_OR_PASSWORD }

/** PEM-Inhalte; serverName leer = Adresse. */
data class ClientCert(val certPem: String, val keyPem: String, val caPem: String, val serverName: String? = null) {
    override fun toString() = "ClientCert(serverName=$serverName)"
}

data class ServerConfig(
    val host: String,
    val port: Int = 9101,
    val console: String,
    val password: String,
    val pamUser: String? = null,
    val pamPassword: String? = null,
    val auth: AuthMode = AuthMode.PASSWORD,
    val cert: ClientCert? = null,
) {
    // Kennwoerter duerfen nie in Logs landen.
    override fun toString() = "ServerConfig(host=$host, port=$port, console=$console, pam=${pamUser != null}, auth=$auth)"
}
