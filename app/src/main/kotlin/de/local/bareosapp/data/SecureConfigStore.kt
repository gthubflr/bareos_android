package de.local.bareosapp.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import de.local.bareos.core.session.AuthMode
import de.local.bareos.core.session.ClientCert
import de.local.bareos.core.session.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

const val KEY_ALIAS = "bareos-config"
const val CONFIG_FILE = "server.bin"

/** Zugangsdaten, AES-GCM-verschluesselt; der Schluessel verlaesst den Android Keystore nie. */
class SecureConfigStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, CONFIG_FILE))

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey? {
        (keyStore().getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    /** null, wenn nichts gespeichert oder nicht mehr lesbar: dann neu einrichten. */
    suspend fun load(): ServerConfig? = withContext(Dispatchers.IO) {
        runCatching {
            val data = file.readFully()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(create = false)!!, GCMParameterSpec(128, data, 0, 12))
            val o = JSONObject(String(cipher.doFinal(data, 12, data.size - 12)))
            // Fehlende Felder: Einstellungen einer aelteren Version.
            val cert = if (o.optString("certPem").isEmpty() && o.optString("keyPem").isEmpty() && o.optString("caPem").isEmpty()) null
            else ClientCert(o.optString("certPem"), o.optString("keyPem"), o.optString("caPem"), o.optString("serverName").ifEmpty { null })
            ServerConfig(
                o.getString("host"), o.getInt("port"), o.getString("console"), o.getString("password"),
                o.optString("pamUser").ifEmpty { null }, o.optString("pamPassword").ifEmpty { null },
                AuthMode.entries.firstOrNull { it.name == o.optString("auth") } ?: AuthMode.PASSWORD, cert,
            )
        }.getOrNull()
    }

    suspend fun save(c: ServerConfig) = withContext(Dispatchers.IO) {
        val json = JSONObject()
            .put("host", c.host).put("port", c.port).put("console", c.console).put("password", c.password)
            .put("pamUser", c.pamUser.orEmpty()).put("pamPassword", c.pamPassword.orEmpty())
            .put("auth", c.auth.name)
        c.cert?.let {
            json.put("certPem", it.certPem).put("keyPem", it.keyPem).put("caPem", it.caPem).put("serverName", it.serverName.orEmpty())
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        val data = cipher.iv + cipher.doFinal(json.toString().toByteArray())
        val out = file.startWrite()
        try {
            out.write(data)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) { file.delete() }
}
