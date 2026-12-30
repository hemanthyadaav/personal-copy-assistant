package com.hemanthyadaav.personalcopyassistant.hid

import org.junit.Assert.assertEquals
import org.junit.Test

class HidKeyMapTest {

    @Test
    fun encodesNumericOtpWithTrim() {
        val result = HidKeyMap.encode("  482910 \n", trimWhitespace = true, appendEnter = false)
        assertEquals(0, result.skippedCount)
        assertEquals(6, result.strokes.size)
        // '4' -> 0x21, '8' -> 0x25, '2' -> 0x1F, '9' -> 0x26, '1' -> 0x1E, '0' -> 0x27
        val expectedCodes = listOf(0x21, 0x25, 0x1F, 0x26, 0x1E, 0x27).map { it.toByte() }
        assertEquals(expectedCodes, result.strokes.map { it.usageCode })
        assertEquals(List(6) { HidKeyMap.MOD_NONE }, result.strokes.map { it.modifier })
    }

    @Test
    fun appendsEnterWhenEnabled() {
        val result = HidKeyMap.encode("123456", trimWhitespace = true, appendEnter = true)
        assertEquals(7, result.strokes.size)
        assertEquals(HidKeyMap.KEY_ENTER, result.strokes.last().usageCode)
        assertEquals(HidKeyMap.MOD_NONE, result.strokes.last().modifier)
    }

    @Test
    fun handlesMixedCaseAndSymbols() {
        val result = HidKeyMap.encode("Ab-9!", trimWhitespace = false, appendEnter = false)
        assertEquals(0, result.skippedCount)
        assertEquals(5, result.strokes.size)
        assertEquals(HidKeyStroke(HidKeyMap.MOD_LEFT_SHIFT, 0x04), result.strokes[0]) // 'A'
        assertEquals(HidKeyStroke(HidKeyMap.MOD_NONE, 0x05), result.strokes[1])       // 'b'
        assertEquals(HidKeyStroke(HidKeyMap.MOD_NONE, 0x2D), result.strokes[2])       // '-'
        assertEquals(HidKeyStroke(HidKeyMap.MOD_NONE, 0x26), result.strokes[3])       // '9'
        assertEquals(HidKeyStroke(HidKeyMap.MOD_LEFT_SHIFT, 0x1E), result.strokes[4]) // '!'
    }

    @Test
    fun skipsNonAsciiAndCountsSkipped() {
        val result = HidKeyMap.encode("12🔑34", trimWhitespace = true, appendEnter = false)
        assertEquals(4, result.strokes.size)
        // Emoji is a UTF-16 surrogate pair (2 Char code units)
        assertEquals(2, result.skippedCount)
    }
}
