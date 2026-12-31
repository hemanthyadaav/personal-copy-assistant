package com.hemanthyadaav.personalcopyassistant.auto

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.hemanthyadaav.personalcopyassistant.bt.BtClipboardClient
import com.hemanthyadaav.personalcopyassistant.bt.BtSendResult
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local AccessibilityService (included only in the `autosync` flavor) that detects copy events
 * across apps, briefly takes window focus via a 1x1 transparent TYPE_ACCESSIBILITY_OVERLAY view
 * to read the clipboard in compliance with Android 10-15 privacy rules, and pushes changed text
 * straight to your paired Mac's clipboard over Bluetooth RFCOMM for Cmd+V.
 */
class ClipboardAutoSyncService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var prefs: AppPreferences

    private var pendingCheckRunnable: Runnable? = null
    private var lastSyncedText: String? = null
    private var lastClipTimestamp: Long = -1L
    private var overlayInFlight = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = AppPreferences(this)
        BtClipboardClient.init(this)
        _isRunning.value = true
        Log.d(TAG, "ClipboardAutoSyncService connected")
    }

    override fun onDestroy() {
        _isRunning.value = false
        pendingCheckRunnable?.let(mainHandler::removeCallbacks)
        super.onDestroy()
    }

    override fun onInterrupt() {
        // No ongoing feedback to interrupt
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!prefs.load().autoSyncOnCopy) return

        val pkg = event.packageName?.toString().orEmpty()
        if (pkg == packageName) return

        val isCopySignal = when (event.eventType) {
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val joined = event.text.joinToString(" ").lowercase()
                joined.contains("copied") || joined.contains("clipboard")
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val desc = event.contentDescription?.toString()?.lowercase().orEmpty()
                val txt = event.text.joinToString(" ").lowercase()
                desc.contains("copy") || txt == "copy" || txt.contains("copy code") || txt.contains("copy otp")
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            -> {
                if (pkg == "com.android.systemui") {
                    val cls = event.className?.toString()?.lowercase().orEmpty()
                    val joined = event.text.joinToString(" ").lowercase()
                    val desc = event.contentDescription?.toString()?.lowercase().orEmpty()
                    cls.contains("clipboard") ||
                        joined.contains("copied") ||
                        desc.contains("copied") ||
                        desc.contains("clipboard") ||
                        event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                } else {
                    false
                }
            }
            else -> false
        }

        if (isCopySignal) {
            Log.d(TAG, "Copy signal detected: type=${event.eventType} pkg=$pkg cls=${event.className}")
            scheduleClipboardRead()
        }
    }

    private fun scheduleClipboardRead() {
        pendingCheckRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable { readClipboardViaTinyFocusOverlay() }
        pendingCheckRunnable = runnable
        mainHandler.postDelayed(runnable, DEBOUNCE_MS)
    }

    private fun readClipboardViaTinyFocusOverlay() {
        if (overlayInFlight) return
        overlayInFlight = true

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        var removed = false

        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        lateinit var probeView: View

        fun cleanup() {
            if (!removed) {
                removed = true
                runCatching { wm.removeViewImmediate(probeView) }
                overlayInFlight = false
            }
        }

        val safetyTimeout = Runnable {
            Log.d(TAG, "Focus overlay timed out without gaining focus")
            cleanup()
        }

        probeView = object : View(this) {
            private var handled = false

            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (!hasWindowFocus || handled) return
                handled = true
                mainHandler.removeCallbacks(safetyTimeout)
                try {
                    handleClipboardRead()
                } finally {
                    mainHandler.post { cleanup() }
                }
            }
        }

        try {
            wm.addView(probeView, params)
            mainHandler.postDelayed(safetyTimeout, OVERLAY_TIMEOUT_MS)
        } catch (e: Exception) {
            Log.w(TAG, "Could not attach focus overlay", e)
            overlayInFlight = false
        }
    }

    private fun handleClipboardRead() {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        val desc = clipboard.primaryClipDescription
        val timestamp = desc?.timestamp ?: -1L
        val clip = clipboard.primaryClip ?: return
        if (clip.itemCount == 0) return

        val text = clip.getItemAt(0).coerceToText(this)?.toString()
        if (text.isNullOrBlank()) return

        if (timestamp > 0 && timestamp == lastClipTimestamp) return
        if (timestamp <= 0 && text == lastSyncedText) return

        lastClipTimestamp = timestamp
        lastSyncedText = text

        Log.d(TAG, "Auto-syncing ${text.length} chars to Mac clipboard over Bluetooth")
        BtClipboardClient.sendTextAsync(text) { result ->
            when (result) {
                is BtSendResult.Success -> {
                    Toast.makeText(
                        applicationContext,
                        "Copied to Mac (${result.charCount} chars) — Cmd+V",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                is BtSendResult.Failure -> {
                    Log.w(TAG, "Auto-sync send failed: ${result.reason}")
                }
            }
        }
    }

    companion object {
        private const val TAG = "ClipboardAutoSync"
        private const val DEBOUNCE_MS = 220L
        private const val OVERLAY_TIMEOUT_MS = 450L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
