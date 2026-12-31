package com.hemanthyadaav.personalcopyassistant.bt

import java.util.UUID

object BtClipboardProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("7E3B1000-4A2C-4F91-9D3E-8B5F2A1C0001")

    const val ACK_OK: Int = 0x00
    const val ACK_MALFORMED: Int = 0x02

    /**
     * Encodes clipboard text as a 4-byte big-endian length-prefixed UTF-8 frame
     * for Bluetooth Classic RFCOMM streaming over an OS-paired encrypted link.
     */
    fun encodeFrame(text: String): ByteArray {
        val payload = text.toByteArray(Charsets.UTF_8)
        val len = payload.size
        val frame = ByteArray(4 + len)
        frame[0] = ((len ushr 24) and 0xFF).toByte()
        frame[1] = ((len ushr 16) and 0xFF).toByte()
        frame[2] = ((len ushr 8) and 0xFF).toByte()
        frame[3] = (len and 0xFF).toByte()
        payload.copyInto(frame, destinationOffset = 4)
        return frame
    }
}
