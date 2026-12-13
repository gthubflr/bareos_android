package de.local.bareos.core

import de.local.bareos.core.protocol.DirectorConnection
import de.local.bareos.core.session.BareosError
import kotlin.test.*

/**
 * Director mit Zertifikaten. Vorher im Container: certs.sh verify|cn, dann BAREOS_TLS=verify|cn.
 */
class CertDirectorIT {
    private val mode: String? = System.getenv("BAREOS_TLS")?.takeIf { it.isNotBlank() }
    private fun given(wanted: String, block: () -> Unit): Unit {
        if (itVersion != null && mode == wanted) block() else println("uebersprungen (BAREOS_TLS=$wanted)")
    }

    /** Ab Bareos 26 heisst "Verify Peer = yes": ohne Client-Zertifikat geht nichts. */
    @Test fun newDirectorsWithVerifyPeerNameTheCertificate() = given("verify") {
        if (itVersion!!.toInt() < 26) return@given
        assertFailsWith<BareosError.ClientCertRequired> { DirectorConnection.open(itConfig()) }
    }

    @Test fun directorWithVerifyPeerAcceptsThePassword() = given("verify") {
        if (itVersion!!.toInt() >= 26) return@given
        for (console in listOf("admin", "cert-admin")) {
            DirectorConnection.open(itConfig(console)).use {
                assertContains(it.exec("version"), "Version: ", message = console)
            }
        }
        // gemerkt: weitere Verbindungen fuellen das Director-Log nicht mit Fehlern
        assertTrue(DirectorConnection.usesTls12(itConfig()))
    }

    @Test fun wrongPasswordStaysAuthFailed() = given("verify") {
        assertFailsWith<BareosError.AuthFailed> { DirectorConnection.open(itConfig(password = "falsch")) }
    }

    @Test fun requiredClientCertificateIsNamed() = given("cn") {
        assertFailsWith<BareosError.ClientCertRequired> { DirectorConnection.open(itConfig()) }
    }
}
