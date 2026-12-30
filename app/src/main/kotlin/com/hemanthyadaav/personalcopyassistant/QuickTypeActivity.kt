package com.hemanthyadaav.personalcopyassistant

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.hemanthyadaav.personalcopyassistant.ble.BleClipboardClient
import com.hemanthyadaav.personalcopyassistant.ble.BleSendResult
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import com.hemanthyadaav.personalcopyassistant.data.SendMode
import com.hemanthyadaav.personalcopyassistant.hid.HidKeyboardController
import com.hemanthyadaav.personalcopyassistant.hid.TypeResult

/**
 * Invisible, no-history trampoline Activity launched from the Quick Settings tile,
 * the persistent notification button, or the Android Share menu.
 *
 * Reads the clipboard after obtaining brief window focus (Android 10-15 requirement),
 * sends it over BLE to the Mac clipboard (Cmd+V) or types it via Bluetooth HID depending
 * on the selected mode, and finishes immediately.
 */
class QuickTypeActivity : Activity() {

    private var dispatched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HidKeyboardController.init(this)
        BleClipboardClient.init(this)

        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                dispatched = true
                dispatchAndFinish(sharedText)
                return
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || dispatched) return
        dispatched = true

        val clipboard = getSystemService(ClipboardManager::class.java)
        val text = clipboard?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()

        if (text.isNullOrBlank()) {
            Toast.makeText(applicationContext, "Clipboard is empty", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        dispatchAndFinish(text)
    }

    private fun dispatchAndFinish(text: String) {
        val appCtx = applicationContext
        val mode = AppPreferences(appCtx).load().sendMode
        when (mode) {
            SendMode.BLE_CLIPBOARD -> {
                BleClipboardClient.sendTextAsync(text) { result ->
                    val msg = when (result) {
                        is BleSendResult.Success -> "Copied to ${result.macName} (${result.charCount} chars) — Cmd+V"
                        is BleSendResult.Failure -> result.reason
                    }
                    Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
                }
            }
            SendMode.HID_KEYBOARD -> {
                HidKeyboardController.typeTextAsync(rawText = text, autoConnect = true) { result ->
                    val msg = when (result) {
                        is TypeResult.Success -> "Typed ${result.typedCount} keys to ${result.hostName}"
                        is TypeResult.Failure -> result.reason
                    }
                    Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
        finish()
    }
}
