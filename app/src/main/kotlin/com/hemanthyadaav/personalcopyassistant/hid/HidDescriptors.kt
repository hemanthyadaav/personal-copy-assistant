package com.hemanthyadaav.personalcopyassistant.hid

object HidDescriptors {
    const val KEYBOARD_REPORT_ID: Int = 1
    const val REPORT_SIZE: Int = 8

    /**
     * Standard USB HID Keyboard Report Descriptor with Report ID 1:
     * - 1 byte modifier bitmap (Ctrl, Shift, Alt, GUI)
     * - 1 byte reserved
     * - 5-bit LED output + 3-bit padding (so macOS recognizes standard HID keyboard)
     * - 6 bytes keycode array (6-key rollover)
     */
    val KEYBOARD_REPORT_DESCRIPTOR: ByteArray = byteArrayOf(
        0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
        0x09.toByte(), 0x06.toByte(), // Usage (Keyboard)
        0xA1.toByte(), 0x01.toByte(), // Collection (Application)
        0x85.toByte(), KEYBOARD_REPORT_ID.toByte(), // Report ID (1)
        0x05.toByte(), 0x07.toByte(), // Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0xE0.toByte(), // Usage Minimum (224 / Left Control)
        0x29.toByte(), 0xE7.toByte(), // Usage Maximum (231 / Right GUI)
        0x15.toByte(), 0x00.toByte(), // Logical Minimum (0)
        0x25.toByte(), 0x01.toByte(), // Logical Maximum (1)
        0x75.toByte(), 0x01.toByte(), // Report Size (1)
        0x95.toByte(), 0x08.toByte(), // Report Count (8)
        0x81.toByte(), 0x02.toByte(), // Input (Data, Variable, Absolute) - Modifier byte
        0x95.toByte(), 0x01.toByte(), // Report Count (1)
        0x75.toByte(), 0x08.toByte(), // Report Size (8)
        0x81.toByte(), 0x01.toByte(), // Input (Constant) - Reserved byte
        0x95.toByte(), 0x05.toByte(), // Report Count (5)
        0x75.toByte(), 0x01.toByte(), // Report Size (1)
        0x05.toByte(), 0x08.toByte(), // Usage Page (LEDs)
        0x19.toByte(), 0x01.toByte(), // Usage Minimum (1 / Num Lock)
        0x29.toByte(), 0x05.toByte(), // Usage Maximum (5 / Kana)
        0x91.toByte(), 0x02.toByte(), // Output (Data, Variable, Absolute) - LED report
        0x95.toByte(), 0x01.toByte(), // Report Count (1)
        0x75.toByte(), 0x03.toByte(), // Report Size (3)
        0x91.toByte(), 0x01.toByte(), // Output (Constant) - LED padding
        0x95.toByte(), 0x06.toByte(), // Report Count (6)
        0x75.toByte(), 0x08.toByte(), // Report Size (8)
        0x15.toByte(), 0x00.toByte(), // Logical Minimum (0)
        0x25.toByte(), 0x65.toByte(), // Logical Maximum (101)
        0x05.toByte(), 0x07.toByte(), // Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0x00.toByte(), // Usage Minimum (0)
        0x29.toByte(), 0x65.toByte(), // Usage Maximum (101)
        0x81.toByte(), 0x00.toByte(), // Input (Data, Array) - 6 keycodes
        0xC0.toByte(),                // End Collection
    )

    val EMPTY_REPORT: ByteArray = ByteArray(REPORT_SIZE)
}
