package de.local.bareos.core.protocol

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

fun md5Hex(s: String): String =
    MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

fun hmacMd5(key: ByteArray, data: ByteArray): ByteArray =
    Mac.getInstance("HmacMD5").run { init(SecretKeySpec(key, "HmacMD5")); doFinal(data) }

private const val DIGITS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

/** Bareos-eigenes Base64. compatible=false: Bytes werden vorzeichenbehaftet behandelt. */
fun bareosBase64(bytes: ByteArray, compatible: Boolean): String {
    val out = StringBuilder()
    var reg = 0
    var rem = 0
    var i = 0
    while (i < bytes.size) {
        if (rem < 6) {
            reg = reg shl 8
            reg = reg or if (compatible) bytes[i].toInt() and 0xff else bytes[i].toInt()
            i++
            rem += 8
        }
        out.append(DIGITS[(reg shr (rem - 6)) and 0x3f])
        rem -= 6
    }
    if (rem > 0) {
        val tail = reg and ((1 shl rem) - 1)
        out.append(DIGITS[if (compatible) tail shl (6 - rem) else tail])
    }
    return out.toString()
}
