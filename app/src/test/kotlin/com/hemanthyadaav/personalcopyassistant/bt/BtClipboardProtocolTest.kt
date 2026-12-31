package com.hemanthyadaav.personalcopyassistant.bt

import org.junit.Assert.assertEquals
import org.junit.Test

class BtClipboardProtocolTest {

    @Test
    fun encodesLengthPrefixedFrameForOtp() {
        val frame = BtClipboardProtocol.encodeFrame("123456")
        val len = ((frame[0].toInt() and 0xFF) shl 24) or
            ((frame[1].toInt() and 0xFF) shl 16) or
            ((frame[2].toInt() and 0xFF) shl 8) or
            (frame[3].toInt() and 0xFF)
        assertEquals(6, len)
        assertEquals("123456", frame.copyOfRange(4, frame.size).toString(Charsets.UTF_8))
    }

    @Test
    fun encodesUtf8MultilineTextAccurately() {
        val text = "Line 1 🚀\nhttps://example.com?otp=482910"
        val frame = BtClipboardProtocol.encodeFrame(text)
        val len = ((frame[0].toInt() and 0xFF) shl 24) or
            ((frame[1].toInt() and 0xFF) shl 16) or
            ((frame[2].toInt() and 0xFF) shl 8) or
            (frame[3].toInt() and 0xFF)
        assertEquals(frame.size - 4, len)
        assertEquals(text, frame.copyOfRange(4, frame.size).toString(Charsets.UTF_8))
    }
}
