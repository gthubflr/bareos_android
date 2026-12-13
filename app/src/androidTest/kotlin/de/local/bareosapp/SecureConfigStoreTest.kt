package de.local.bareosapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.local.bareos.core.session.AuthMode
import de.local.bareos.core.session.ClientCert
import de.local.bareos.core.session.ServerConfig
import de.local.bareosapp.data.CONFIG_FILE
import de.local.bareosapp.data.KEY_ALIAS
import de.local.bareosapp.data.SecureConfigStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher

@RunWith(AndroidJUnit4::class)
class SecureConfigStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = SecureConfigStore(context)
    private val config = ServerConfig("backup.lan", 9101, "admin", "streng-geheim", "pam", "pam-geheim")

    @After fun cleanUp() = runBlocking<Unit> { store.clear() }

    @Test fun roundTrip() = runBlocking {
        store.save(config)
        assertEquals(config, SecureConfigStore(context).load())
    }

    @Test fun fileContainsNoPlaintext() = runBlocking {
        store.save(config)
        val raw = File(context.filesDir, CONFIG_FILE).readBytes().toString(Charsets.ISO_8859_1)
        for (secret in listOf("streng-geheim", "pam-geheim", "backup.lan", "admin")) assertFalse(secret, raw.contains(secret))
    }

    @Test fun corruptedFileLoadsNull() = runBlocking {
        store.save(config)
        File(context.filesDir, CONFIG_FILE).writeBytes(byteArrayOf(1, 2, 3))
        assertNull(store.load())
    }

    @Test fun deletedKeystoreKeyLoadsNull() = runBlocking {
        store.save(config)
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS)
        assertNull(store.load())
        store.save(config)
        assertEquals(config, store.load())
    }

    @Test fun certificateSettingsRoundTripEncrypted() = runBlocking {
        val withCert = config.copy(auth = AuthMode.CERTIFICATE_OR_PASSWORD, cert = ClientCert("CERT-TEXT", "KEY-GEHEIM", "CA-TEXT", "dir.test"))
        store.save(withCert)
        assertEquals(withCert, store.load())
        assertFalse(File(context.filesDir, CONFIG_FILE).readBytes().toString(Charsets.ISO_8859_1).contains("KEY-GEHEIM"))
    }

    /** Einstellungen der Version 1.0 muessen nach dem Update weiter gelten. */
    @Test fun settingsOfOldVersionStillLoad() = runBlocking {
        store.save(config) // legt den Schluessel an
        val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(KEY_ALIAS, null)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val old = """{"host":"h","port":9101,"console":"c","password":"p","pamUser":"","pamPassword":""}"""
        File(context.filesDir, CONFIG_FILE).writeBytes(cipher.iv + cipher.doFinal(old.toByteArray()))
        assertEquals(ServerConfig("h", 9101, "c", "p"), store.load())
    }
}
