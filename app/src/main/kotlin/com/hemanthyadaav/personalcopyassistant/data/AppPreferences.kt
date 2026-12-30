package com.hemanthyadaav.personalcopyassistant.data

import android.content.Context
import androidx.core.content.edit

enum class SendMode {
    BLE_CLIPBOARD,
    HID_KEYBOARD,
}

data class UserSettings(
    val sendMode: SendMode = SendMode.BLE_CLIPBOARD,
    val lastDeviceAddress: String? = null,
    val lastDeviceName: String? = null,
    val pressEnterAfterTyping: Boolean = false,
    val trimWhitespace: Boolean = true,
    val blePairingPin: String = "",
    val autoSyncOnCopy: Boolean = true,
)

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UserSettings {
        val rawMode = prefs.getString(KEY_SEND_MODE, SendMode.BLE_CLIPBOARD.name)
        val mode = runCatching { SendMode.valueOf(rawMode ?: SendMode.BLE_CLIPBOARD.name) }
            .getOrDefault(SendMode.BLE_CLIPBOARD)
        return UserSettings(
            sendMode = mode,
            lastDeviceAddress = prefs.getString(KEY_LAST_ADDRESS, null),
            lastDeviceName = prefs.getString(KEY_LAST_NAME, null),
            pressEnterAfterTyping = prefs.getBoolean(KEY_PRESS_ENTER, false),
            trimWhitespace = prefs.getBoolean(KEY_TRIM_WHITESPACE, true),
            blePairingPin = prefs.getString(KEY_BLE_PIN, "") ?: "",
            autoSyncOnCopy = prefs.getBoolean(KEY_AUTO_SYNC, true),
        )
    }

    fun setSendMode(mode: SendMode) {
        prefs.edit { putString(KEY_SEND_MODE, mode.name) }
    }

    fun saveLastDevice(address: String, name: String) {
        prefs.edit {
            putString(KEY_LAST_ADDRESS, address)
            putString(KEY_LAST_NAME, name)
        }
    }

    fun setPressEnterAfterTyping(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_PRESS_ENTER, enabled) }
    }

    fun setTrimWhitespace(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_TRIM_WHITESPACE, enabled) }
    }

    fun setBlePairingPin(pin: String) {
        prefs.edit { putString(KEY_BLE_PIN, pin.filter { it.isDigit() }.take(6)) }
    }

    fun setAutoSyncOnCopy(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_SYNC, enabled) }
    }

    private companion object {
        const val PREFS_NAME = "personal_copy_assistant_prefs"
        const val KEY_SEND_MODE = "send_mode"
        const val KEY_LAST_ADDRESS = "last_device_address"
        const val KEY_LAST_NAME = "last_device_name"
        const val KEY_PRESS_ENTER = "press_enter_after_typing"
        const val KEY_TRIM_WHITESPACE = "trim_whitespace"
        const val KEY_BLE_PIN = "ble_pairing_pin"
        const val KEY_AUTO_SYNC = "auto_sync_on_copy"
    }
}
