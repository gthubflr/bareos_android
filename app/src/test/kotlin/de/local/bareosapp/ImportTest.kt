package de.local.bareosapp

import de.local.bareosapp.ui.setup.PemKind
import de.local.bareosapp.ui.setup.describePem
import org.junit.Assert.*
import org.junit.Test

class ImportTest {
    private fun pem(name: String) = javaClass.getResource("/$name")!!.readText()

    @Test fun certificateShowsNameAndExpiry() {
        val text = describePem(PemKind.CERTIFICATE, pem("rsa.pem"))
        assertTrue(text, text.startsWith("console, eins · gültig bis "))
        assertTrue(describePem(PemKind.CA, pem("rsa.pem")).startsWith("console, eins"))
    }

    @Test fun keyIsRecognised() = assertEquals("Schlüssel geladen (RSA)", describePem(PemKind.KEY, pem("rsa-pkcs8.key")))

    @Test fun wrongFileIsExplained() {
        assertThrows(IllegalArgumentException::class.java) { describePem(PemKind.CERTIFICATE, pem("rsa-pkcs8.key")) }
        assertThrows(IllegalArgumentException::class.java) { describePem(PemKind.KEY, pem("encrypted.key")) }
        assertThrows(IllegalArgumentException::class.java) { describePem(PemKind.CA, "irgendwas") }
    }
}
