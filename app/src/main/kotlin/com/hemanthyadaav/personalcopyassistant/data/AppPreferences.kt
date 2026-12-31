package com.hemanthyadaav.personalcopyassistant.data

import android.content.Context
import androidx.core.content.edit

data class UserSettings(
    val lastDeviceAddress: String? = null,
    val lastDeviceName: String? = null,
    val autoSyncOnCopy: Boolean = true,
)

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UserSettings = UserSettings(
        lastDeviceAddress = prefs.getString(KEY_LAST_ADDRESS, null),
        lastDeviceName = prefs.getString(KEY_LAST_NAME, null),
        autoSyncOnCopy = prefs.getBoolean(KEY_AUTO_SYNC, true),
    )

    fun saveLastDevice(address: String, name: String) {
        prefs.edit {
            putString(KEY_LAST_ADDRESS, address)
            putString(KEY_LAST_NAME, name)
        }
    }

    fun setAutoSyncOnCopy(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_SYNC, enabled) }
    }

    private companion object {
        const val PREFS_NAME = "personal_copy_assistant_prefs"
        const val KEY_LAST_ADDRESS = "last_device_address"
        const val KEY_LAST_NAME = "last_device_name"
        const val KEY_AUTO_SYNC = "auto_sync_on_copy"
    }
}
