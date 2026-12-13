package de.local.bareos.core.protocol

import de.local.bareos.core.session.BareosError
import de.local.bareos.core.session.ClientCert
import java.io.IOException
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.*

/**
 * TLS mit Client-Zertifikat. Das Server-Zertifikat muss zur angegebenen CA passen
 * und den erwarteten Namen tragen.
 */
internal fun certificateTls(raw: Socket, host: String, port: Int, cert: ClientCert): SSLSocket {
    val chain = parseCertificates(cert.certPem)
    val key = parsePrivateKey(cert.keyPem)
    checkKeyMatches(chain.first(), key)
    val authorities = parseCertificates(cert.caPem)

    val keys = KeyStore.getInstance("PKCS12").apply {
        load(null, null)
        setKeyEntry("client", key, CharArray(0), chain.toTypedArray())
    }
    val trust = KeyStore.getInstance("PKCS12").apply {
        load(null, null)
        authorities.forEachIndexed { i, c -> setCertificateEntry("ca$i", c) }
    }
    val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, CharArray(0)) }
    val trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trust) }
    val context = SSLContext.getInstance("TLS").apply { init(keyManagers.keyManagers, trustManagers.trustManagers, null) }

    val socket = context.socketFactory.createSocket(raw, host, port, true) as SSLSocket
    try {
        socket.useClientMode = true
        socket.startHandshake()
    } catch (e: SocketTimeoutException) {
        throw BareosError.Timeout()
    } catch (e: IOException) {
        if (generateSequence<Throwable>(e) { it.cause }.any { it is CertificateException }) {
            throw BareosError.ServerCertUntrusted("Das Server-Zertifikat passt nicht zur geladenen CA.")
        }
        throw BareosError.CertRejected("(${e.message.orEmpty().take(120)})")
    }
    checkServerName(socket.session.peerCertificates.first() as X509Certificate, cert.serverName?.trim().orEmpty().ifEmpty { host })
    return socket
}

private fun checkServerName(certificate: X509Certificate, expected: String) {
    val alternatives = certificate.subjectAlternativeNames.orEmpty()
        .filter { it[0] == 2 || it[0] == 7 } // DNS, IP
        .map { it[1].toString() }
    val name = commonName(certificate)
    if ((alternatives + listOfNotNull(name)).none { it.equals(expected, ignoreCase = true) }) {
        throw BareosError.ServerCertUntrusted(
            "Das Server-Zertifikat heißt „${name ?: alternatives.firstOrNull() ?: "?"}“, erwartet wird „$expected“. " +
                "Trage den Namen unter „Server-Name im Zertifikat“ ein, wenn er stimmt."
        )
    }
}
