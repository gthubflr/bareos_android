package de.local.bareos.core.protocol

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo
import org.bouncycastle.openssl.PEMEncryptedKeyPair
import org.bouncycastle.openssl.PEMKeyPair
import org.bouncycastle.openssl.PEMParser
import org.bouncycastle.pkcs.PKCS8EncryptedPrivateKeyInfo
import java.io.StringReader
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec

private val CERT_BLOCK = Regex("-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----", RegexOption.DOT_MATCHES_ALL)

/** Alle Zertifikate der Datei, in ihrer Reihenfolge. */
fun parseCertificates(pem: String): List<X509Certificate> {
    val factory = CertificateFactory.getInstance("X.509")
    val certificates = try {
        CERT_BLOCK.findAll(pem).map { factory.generateCertificate(it.value.byteInputStream()) as X509Certificate }.toList()
    } catch (e: Exception) {
        throw IllegalArgumentException("Das Zertifikat ist beschädigt")
    }
    require(certificates.isNotEmpty()) { "Die Datei enthält kein Zertifikat im PEM-Format" }
    return certificates
}

/** Privater Schlüssel ohne Passphrase (PKCS#8, RSA oder EC im alten Format). */
fun parsePrivateKey(pem: String): PrivateKey {
    val info: PrivateKeyInfo? = try {
        PEMParser(StringReader(pem)).use { parser ->
            var found: PrivateKeyInfo? = null
            while (found == null) {
                val next = parser.readObject() ?: break
                found = when (next) {
                    is PrivateKeyInfo -> next
                    is PEMKeyPair -> next.privateKeyInfo
                    is PEMEncryptedKeyPair, is PKCS8EncryptedPrivateKeyInfo ->
                        throw IllegalArgumentException("Schlüssel mit Passphrase werden nicht unterstützt")
                    else -> null // Zertifikate, EC-Parameter
                }
            }
            found
        }
    } catch (e: IllegalArgumentException) {
        throw e
    } catch (e: Exception) {
        throw IllegalArgumentException("Der Schlüssel ist beschädigt")
    }
    requireNotNull(info) { "Die Datei enthält keinen privaten Schlüssel im PEM-Format" }
    val algorithm = when (info.privateKeyAlgorithm.algorithm.id) {
        "1.2.840.113549.1.1.1", "1.2.840.113549.1.1.10" -> "RSA"
        "1.2.840.10045.2.1" -> "EC"
        "1.3.101.112" -> "Ed25519"
        else -> throw IllegalArgumentException("Unbekannte Schlüsselart")
    }
    return KeyFactory.getInstance(algorithm).generatePrivate(PKCS8EncodedKeySpec(info.encoded))
}

fun checkKeyMatches(certificate: X509Certificate, key: PrivateKey) {
    val algorithm = when (certificate.publicKey.algorithm) {
        "RSA" -> "SHA256withRSA"
        "EC" -> "SHA256withECDSA"
        else -> certificate.publicKey.algorithm
    }
    val probe = "bareos".toByteArray()
    val matches = runCatching {
        val signed = Signature.getInstance(algorithm).run { initSign(key); update(probe); sign() }
        Signature.getInstance(algorithm).run { initVerify(certificate.publicKey); update(probe); verify(signed) }
    }.getOrDefault(false)
    require(matches) { "Der Schlüssel passt nicht zum Zertifikat" }
}

/** CN aus dem Zertifikat (javax.naming gibt es auf Android nicht). */
fun commonName(certificate: X509Certificate): String? {
    val dn = certificate.subjectX500Principal.getName("RFC2253")
    val parts = mutableListOf(StringBuilder())
    var i = 0
    while (i < dn.length) {
        val c = dn[i]
        if (c == '\\' && i + 1 < dn.length) {
            parts.last().append(dn[i + 1]); i += 2; continue
        }
        if (c == ',' || c == '+') parts += StringBuilder() else parts.last().append(c)
        i++
    }
    return parts.map { it.toString() }.firstOrNull { it.startsWith("CN=", ignoreCase = true) }?.substring(3)
}
