package com.hemanthyadaav.personalcopyassistant.hid

data class HidKeyStroke(
    val modifier: Byte,
    val usageCode: Byte,
) {
    fun toReport(): ByteArray = byteArrayOf(
        modifier,
        0x00,
        usageCode,
        0x00,
        0x00,
        0x00,
        0x00,
        0x00,
    )
}

data class EncodedText(
    val strokes: List<HidKeyStroke>,
    val skippedCount: Int,
)

/**
 * US QWERTY USB HID Keyboard Usage Table (Page 0x07) encoder for printable ASCII, Tab, and Enter.
 */
object HidKeyMap {
    const val MOD_NONE: Byte = 0x00
    const val MOD_LEFT_SHIFT: Byte = 0x02

    const val KEY_ENTER: Byte = 0x28
    const val KEY_TAB: Byte = 0x2B
    const val KEY_SPACE: Byte = 0x2C

    private val CHAR_MAP: Map<Char, HidKeyStroke> = buildMap {
        // Letters a-z / A-Z (0x04..0x1D)
        for (offset in 0..25) {
            val code = (0x04 + offset).toByte()
            put(('a' + offset), HidKeyStroke(MOD_NONE, code))
            put(('A' + offset), HidKeyStroke(MOD_LEFT_SHIFT, code))
        }

        // Digits 1-9 (0x1E..0x26) and 0 (0x27)
        val digitUnshifted = "1234567890"
        val digitShifted = "!@#$%^&*()"
        for (i in digitUnshifted.indices) {
            val code = (0x1E + i).toByte()
            put(digitUnshifted[i], HidKeyStroke(MOD_NONE, code))
            put(digitShifted[i], HidKeyStroke(MOD_LEFT_SHIFT, code))
        }

        // Whitespace / control
        put('\n', HidKeyStroke(MOD_NONE, KEY_ENTER))
        put('\t', HidKeyStroke(MOD_NONE, KEY_TAB))
        put(' ', HidKeyStroke(MOD_NONE, KEY_SPACE))

        // Punctuation (US QWERTY)
        put('-', HidKeyStroke(MOD_NONE, 0x2D))
        put('_', HidKeyStroke(MOD_LEFT_SHIFT, 0x2D))
        put('=', HidKeyStroke(MOD_NONE, 0x2E))
        put('+', HidKeyStroke(MOD_LEFT_SHIFT, 0x2E))
        put('[', HidKeyStroke(MOD_NONE, 0x2F))
        put('{', HidKeyStroke(MOD_LEFT_SHIFT, 0x2F))
        put(']', HidKeyStroke(MOD_NONE, 0x30))
        put('}', HidKeyStroke(MOD_LEFT_SHIFT, 0x30))
        put('\\', HidKeyStroke(MOD_NONE, 0x31))
        put('|', HidKeyStroke(MOD_LEFT_SHIFT, 0x31))
        put(';', HidKeyStroke(MOD_NONE, 0x33))
        put(':', HidKeyStroke(MOD_LEFT_SHIFT, 0x33))
        put('\'', HidKeyStroke(MOD_NONE, 0x34))
        put('"', HidKeyStroke(MOD_LEFT_SHIFT, 0x34))
        put('`', HidKeyStroke(MOD_NONE, 0x35))
        put('~', HidKeyStroke(MOD_LEFT_SHIFT, 0x35))
        put(',', HidKeyStroke(MOD_NONE, 0x36))
        put('<', HidKeyStroke(MOD_LEFT_SHIFT, 0x36))
        put('.', HidKeyStroke(MOD_NONE, 0x37))
        put('>', HidKeyStroke(MOD_LEFT_SHIFT, 0x37))
        put('/', HidKeyStroke(MOD_NONE, 0x38))
        put('?', HidKeyStroke(MOD_LEFT_SHIFT, 0x38))
    }

    fun encode(
        rawText: String,
        trimWhitespace: Boolean = true,
        appendEnter: Boolean = false,
    ): EncodedText {
        val text = if (trimWhitespace) rawText.trim() else rawText
        val strokes = ArrayList<HidKeyStroke>(text.length + if (appendEnter) 1 else 0)
        var skipped = 0
        for (ch in text) {
            if (ch == '\r') continue
            val stroke = CHAR_MAP[ch]
            if (stroke != null) {
                strokes.add(stroke)
            } else {
                skipped++
            }
        }
        if (appendEnter && strokes.isNotEmpty()) {
            strokes.add(HidKeyStroke(MOD_NONE, KEY_ENTER))
        }
        return EncodedText(strokes = strokes, skippedCount = skipped)
    }
}
