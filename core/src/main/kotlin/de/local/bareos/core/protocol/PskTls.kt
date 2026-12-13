package de.local.bareos.core.protocol

import org.bouncycastle.tls.*
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto
import java.io.IOException
import java.security.SecureRandom
import java.util.Vector

/**
 * TLS ausschliesslich mit Pre-Shared-Key. Eine Zertifikats-Anmeldung des Servers wird
 * abgelehnt: ohne Pruefung waere sie angreifbar.
 */
internal class PskTlsClient private constructor(
    private val crypto13: BcTlsCrypto,
    private val identity: ByteArray,
    private val key: ByteArray,
    private val versions: Array<ProtocolVersion>,
) : org.bouncycastle.tls.PSKTlsClient(crypto13, BasicTlsPSKIdentity(identity, key)) {

    constructor(identity: ByteArray, key: ByteArray, tls13: Boolean) : this(
        BcTlsCrypto(SecureRandom()), identity, key,
        if (tls13) arrayOf(ProtocolVersion.TLSv13, ProtocolVersion.TLSv12) else arrayOf(ProtocolVersion.TLSv12),
    )

    private var pskSelected13 = false

    override fun getSupportedVersions(): Array<ProtocolVersion> = versions

    override fun getSupportedCipherSuites(): IntArray = intArrayOf(
        // TLS 1.3 (OpenSSL-PSK-Callback verlangt SHA-256)
        CipherSuite.TLS_AES_128_GCM_SHA256,
        CipherSuite.TLS_CHACHA20_POLY1305_SHA256,
        // TLS 1.2, nur PSK-Verfahren
        CipherSuite.TLS_ECDHE_PSK_WITH_CHACHA20_POLY1305_SHA256,
        CipherSuite.TLS_DHE_PSK_WITH_AES_256_GCM_SHA384,
        CipherSuite.TLS_DHE_PSK_WITH_AES_128_GCM_SHA256,
        CipherSuite.TLS_PSK_WITH_AES_256_GCM_SHA384,
        CipherSuite.TLS_PSK_WITH_AES_128_GCM_SHA256,
        CipherSuite.TLS_PSK_WITH_AES_256_CBC_SHA,
    )

    override fun getExternalPSKs(): Vector<Any>? =
        if (ProtocolVersion.TLSv13 !in versions) null
        else Vector<Any>().apply { add(BasicTlsPSKExternal(identity, crypto13.createSecret(key), PRFAlgorithm.tls13_hkdf_sha256)) }

    override fun notifySelectedPSK(selectedPSK: TlsPSK?) {
        pskSelected13 = selectedPSK != null
    }

    override fun getAuthentication(): TlsAuthentication =
        throw TlsFatalAlert(AlertDescription.handshake_failure, "Server bietet kein TLS-PSK an")

    override fun notifyHandshakeComplete() {
        super.notifyHandshakeComplete()
        if (context.securityParametersConnection.negotiatedVersion == ProtocolVersion.TLSv13 && !pskSelected13) {
            throw IOException("TLS ohne PSK")
        }
    }
}
