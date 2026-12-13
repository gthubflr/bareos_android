package de.local.bareos.core

import de.local.bareos.core.protocol.DirectorConnection
import de.local.bareos.core.session.*
import java.io.File
import kotlin.test.*

/** Anmeldung mit Client-Zertifikat. certs.sh verify|cn im Container, dann BAREOS_TLS=verify|cn; ohne: Director ohne Zertifikate. */
class CertAuthIT {
    private val mode: String = System.getenv("BAREOS_TLS").orEmpty()
    private fun file(name: String) = File("/var/lib/machines/bareos-test-$itVersion/etc/bareos/tls/$name").readText()
    private fun cert(client: String = "console.test", name: String? = "dir.test") =
        ClientCert(file("$client.pem"), file("$client.key"), file("ca.pem"), name)
    private fun config(auth: AuthMode, cert: ClientCert = cert()) = itConfig().copy(auth = auth, cert = cert)

    private fun given(vararg modes: String, block: () -> Unit): Unit {
        if (itVersion != null && mode in modes) block() else println("uebersprungen")
    }

    private fun version(c: ServerConfig): String = DirectorConnection.open(c).use {
        assertContains(it.exec("version"), "Version: ")
        it.security
    }

    @Test fun certificateLogin() = given("verify", "cn") {
        assertContains(version(config(AuthMode.CERTIFICATE)), "Zertifikat")
        // Netzwerkbefehle mit Zertifikat genauso wie sonst
        DirectorConnection.open(config(AuthMode.CERTIFICATE)).use {
            it.exec(".api 2 compact=yes")
            assertContains(it.exec("llist jobs"), "\"result\"")
        }
    }

    @Test fun wrongPasswordWithGoodCertificate() = given("verify", "cn") {
        assertFailsWith<BareosError.AuthFailed> { version(config(AuthMode.CERTIFICATE).copy(password = "falsch")) }
    }

    @Test fun certificateWithWrongNameIsRejected() = given("cn") {
        assertFailsWith<BareosError.CertRejected> { version(config(AuthMode.CERTIFICATE, cert("fremd.test"))) }
        assertFailsWith<BareosError.CertRejected> { version(config(AuthMode.CERTIFICATE_OR_PASSWORD, cert("fremd.test"))) }
    }

    @Test fun serverNameMustMatch() = given("cn") {
        val e = assertFailsWith<BareosError.ServerCertUntrusted> { version(config(AuthMode.CERTIFICATE, cert(name = "anderer.test"))) }
        assertContains(e.message!!, "dir.test")
        // leer = Adresse (127.0.0.1) passt nicht zu dir.test
        assertFailsWith<BareosError.ServerCertUntrusted> { version(config(AuthMode.CERTIFICATE, cert(name = null))) }
    }

    @Test fun foreignCaIsRejected() = given("cn") {
        val foreign = object {}.javaClass.getResource("/pem/rsa.pem")!!.readText()
        assertFailsWith<BareosError.ServerCertUntrusted> { version(config(AuthMode.CERTIFICATE, cert().copy(caPem = foreign))) }
    }

    @Test fun passwordFallbackIsReported() = given("") {
        // Director ohne eigene Zertifikate: Zertifikatsweg scheitert, Passwort klappt
        val tls = File("/var/lib/machines/bareos-test-$itVersion/etc/bareos/tls/ca.pem")
        if (!tls.exists()) return@given
        assertContains(version(config(AuthMode.CERTIFICATE_OR_PASSWORD)), "nur Passwort")
    }
}
