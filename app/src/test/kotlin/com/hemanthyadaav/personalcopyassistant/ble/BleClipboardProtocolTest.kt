package com.hemanthyadaav.personalcopyassistant.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class BleClipboardProtocolTest {

    @Test
    fun encodesLengthPrefixedFrameForOtp() {
        val frame = BleClipboardProtocol.encodeFrame(pin = "909156", text = "123456")
        val len = ((frame[0].toInt() and 0xFF) shl 24) or
            ((frame[1].toInt() and 0xFF) shl 16) or
            ((frame[2].toInt() and 0xFF) shl 8) or
            (frame[3].toInt() and 0xFF)
        assertEquals("909156\n123456".toByteArray(Charsets.UTF_8).size, len)
        assertEquals("909156\n123456", frame.copyOfRange(4, frame.size).toString(Charsets.UTF_8))
    }

    @Test
    fun encodesUtf8MultilineTextAccurately() {
        val text = "Line 1 🚀\nhttps://example.com?otp=482910"
        val frame = BleClipboardProtocol.encodeFrame(pin = "112233", text = text)
        val len = ((frame[0].toInt() and 0xFF) shl 24) or
            ((frame[1].toInt() and 0xFF) shl 16) or
            ((frame[2].toInt() and 0xFF) shl 8) or
            (frame[3].toInt() and 0xFF)
        assertEquals(frame.size - 4, len)
        assertEquals("112233\n$text", frame.copyOfRange(4, frame.size).toString(Charsets.UTF_8))
    }
}
