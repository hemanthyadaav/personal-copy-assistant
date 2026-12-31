package com.hemanthyadaav.personalcopyassistant

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.hemanthyadaav.personalcopyassistant.bt.BtClipboardClient
import com.hemanthyadaav.personalcopyassistant.bt.BtSendResult

/**
 * Invisible, no-history trampoline Activity launched from the Quick Settings tile
 * or the Android Share menu ("Share -> Send to Mac").
 *
 * Reads the clipboard after obtaining brief window focus (Android 10-15 requirement),
 * sends it over Bluetooth RFCOMM straight to the paired Mac clipboard (Cmd+V), and finishes.
 */
class QuickTypeActivity : Activity() {

    private var dispatched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BtClipboardClient.init(this)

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
        BtClipboardClient.sendTextAsync(text) { result ->
            val msg = when (result) {
                is BtSendResult.Success -> "Copied to ${result.macName} (${result.charCount} chars) — Cmd+V"
                is BtSendResult.Failure -> result.reason
            }
            Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
