package com.hemanthyadaav.personalcopyassistant.ble

import java.util.UUID

object BleClipboardProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("7E3B1000-4A2C-4F91-9D3E-8B5F2A1C0001")

    const val ACK_OK: Int = 0x00
    const val ACK_WRONG_PIN: Int = 0x01
    const val ACK_MALFORMED: Int = 0x02

    /**
     * Encodes `<6-digit-pin>\n<text>` as a 4-byte big-endian length-prefixed UTF-8 frame
     * for Bluetooth Classic RFCOMM streaming.
     */
    fun encodeFrame(pin: String, text: String): ByteArray {
        val payload = "$pin\n$text".toByteArray(Charsets.UTF_8)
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
