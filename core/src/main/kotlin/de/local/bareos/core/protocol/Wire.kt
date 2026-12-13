package de.local.bareos.core.protocol

import de.local.bareos.core.session.BareosError
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

sealed interface Frame {
    class Data(val bytes: ByteArray) : Frame
    data class Signal(val code: Int) : Frame
}

object Signals {
    const val EOD = -1
    const val TERMINATE = -4
    const val MAIN_PROMPT = -18
    const val SELECT_INPUT = -19
    const val SUB_PROMPT = -27
    const val TEXT_INPUT = -28
}

/** 4 Byte Big-Endian-Laenge, dann Daten. Laenge <= 0 ist ein Signal. */
object Wire {
    const val MAX_FRAME = 64 * 1024 * 1024

    fun writeFrame(out: OutputStream, data: ByteArray) {
        out.write(ByteBuffer.allocate(4 + data.size).putInt(data.size).put(data).array())
        out.flush()
    }

    fun readFrame(input: InputStream): Frame {
        val length = ByteBuffer.wrap(readFully(input, 4)).int
        if (length <= 0) return Frame.Signal(length)
        if (length > MAX_FRAME) throw BareosError.BadResponse("(Blockgroesse $length)")
        return Frame.Data(readFully(input, length))
    }

    private fun readFully(input: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) throw BareosError.ConnectionLost()
            off += r
        }
        return buf
    }
}
