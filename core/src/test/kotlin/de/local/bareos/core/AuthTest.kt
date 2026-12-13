package de.local.bareos.core

import de.local.bareos.core.protocol.*
import de.local.bareos.core.session.ServerConfig
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.*

class AuthTest {
    @Test fun md5OfPassword() = assertEquals("5ebe2294ecd0e0f08eab7690d2a6ee69", md5Hex("secret"))

    @Test fun bareosBase64BothVariants() {
        val d = hmacMd5(md5Hex("secret").toByteArray(), "<1234567890.1700000000@admin>".toByteArray())
        assertEquals("f4TdesKhIiIQGTPVWs8Wiw", bareosBase64(d, compatible = true))
        assertEquals("f4/de8+hIiIQGT/VW88WiD", bareosBase64(d, compatible = false))
    }

    @Test fun toStringHidesPasswords() {
        val s = ServerConfig("h", console = "a", password = "geheim", pamUser = "u", pamPassword = "pamgeheim").toString()
        assertFalse(s.contains("geheim"))
    }

    @Test fun frameRoundTripAndSignal() {
        val out = ByteArrayOutputStream()
        Wire.writeFrame(out, "abc".toByteArray())
        assertContentEquals(byteArrayOf(0, 0, 0, 3, 97, 98, 99), out.toByteArray())
        val sig = Wire.readFrame(ByteArrayInputStream(byteArrayOf(-1, -1, -1, -18)))
        assertEquals(Frame.Signal(-18), sig)
    }

    @Test fun truncatedFrameIsConnectionLost() {
        assertFailsWith<de.local.bareos.core.session.BareosError.ConnectionLost> {
            Wire.readFrame(ByteArrayInputStream(byteArrayOf(0, 0, 0, 9, 1)))
        }
    }

    @Test fun absurdFrameLengthIsBadResponse() {
        assertFailsWith<de.local.bareos.core.session.BareosError.BadResponse> {
            Wire.readFrame(ByteArrayInputStream(byteArrayOf(127, 0, 0, 0)))
        }
    }
}
