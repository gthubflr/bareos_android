package de.local.bareos.core

import de.local.bareos.core.protocol.*
import de.local.bareos.core.session.AuthMode
import de.local.bareos.core.session.ClientCert
import de.local.bareos.core.session.ServerConfig
import kotlin.test.*

private fun pem(name: String) = object {}.javaClass.getResource("/pem/$name")!!.readText()

/** Wegwerf-Schluessel nur fuer Tests. */
class PemTest {
    @Test fun readsTheUsualKeyFormats() {
        checkKeyMatches(parseCertificates(pem("rsa.pem")).first(), parsePrivateKey(pem("rsa-pkcs1.key")))
        checkKeyMatches(parseCertificates(pem("rsa.pem")).first(), parsePrivateKey(pem("rsa-pkcs8.key")))
        checkKeyMatches(parseCertificates(pem("ec.pem")).first(), parsePrivateKey(pem("ec.key")))
    }

    @Test fun combinedFileWorksForBoth() {
        val both = pem("rsa.pem") + pem("rsa-pkcs8.key")
        assertEquals(1, parseCertificates(both).size)
        checkKeyMatches(parseCertificates(both).first(), parsePrivateKey(both))
    }

    @Test fun mistakesAreExplained() {
        assertContains(assertFailsWith<IllegalArgumentException> { parsePrivateKey(pem("encrypted.key")) }.message!!, "Passphrase")
        assertContains(assertFailsWith<IllegalArgumentException> { parsePrivateKey(pem("rsa.pem")) }.message!!, "keinen privaten Schlüssel")
        assertContains(assertFailsWith<IllegalArgumentException> { parseCertificates(pem("ec.key")) }.message!!, "kein Zertifikat")
        assertFailsWith<IllegalArgumentException> { parseCertificates("Unsinn") }
        assertContains(
            assertFailsWith<IllegalArgumentException> { checkKeyMatches(parseCertificates(pem("rsa.pem")).first(), parsePrivateKey(pem("ec.key"))) }.message!!,
            "passt nicht",
        )
    }

    @Test fun commonNameWithComma() = assertEquals("console, eins", commonName(parseCertificates(pem("rsa.pem")).first()))

    @Test fun toStringHidesTheKey() {
        val c = ServerConfig("h", console = "a", password = "p", auth = AuthMode.CERTIFICATE, cert = ClientCert("CERT", "GEHEIMER-KEY", "CA"))
        assertFalse(c.toString().contains("GEHEIMER"))
        assertFalse(c.cert.toString().contains("GEHEIMER"))
    }
}
