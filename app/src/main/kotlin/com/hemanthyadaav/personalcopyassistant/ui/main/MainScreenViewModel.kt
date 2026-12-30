package com.hemanthyadaav.personalcopyassistant.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hemanthyadaav.personalcopyassistant.auto.ClipboardAutoSyncService
import com.hemanthyadaav.personalcopyassistant.ble.BleClipboardClient
import com.hemanthyadaav.personalcopyassistant.ble.BleSendResult
import com.hemanthyadaav.personalcopyassistant.ble.BleUiState
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import com.hemanthyadaav.personalcopyassistant.data.SendMode
import com.hemanthyadaav.personalcopyassistant.data.UserSettings
import com.hemanthyadaav.personalcopyassistant.hid.HidKeyboardController
import com.hemanthyadaav.personalcopyassistant.hid.HidUiState
import com.hemanthyadaav.personalcopyassistant.hid.TypeResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainScreenExtras(
    val settings: UserSettings = UserSettings(),
    val manualText: String = "",
    val clipboardPreview: String? = null,
    val feedbackMessage: String? = null,
)

class MainScreenViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AppPreferences(application)

    val hidState: StateFlow<HidUiState> = HidKeyboardController.state
    val bleState: StateFlow<BleUiState> = BleClipboardClient.state
    val isAutoSyncServiceRunning: StateFlow<Boolean> = ClipboardAutoSyncService.isRunning

    private val _extras = MutableStateFlow(MainScreenExtras(settings = prefs.load()))
    val extras: StateFlow<MainScreenExtras> = _extras.asStateFlow()

    fun reloadSettings() {
        _extras.update { it.copy(settings = prefs.load()) }
    }

    fun setSendMode(mode: SendMode) {
        prefs.setSendMode(mode)
        reloadSettings()
    }

    fun updateBlePin(pin: String) {
        prefs.setBlePairingPin(pin)
        reloadSettings()
    }

    fun setAutoSyncOnCopy(enabled: Boolean) {
        prefs.setAutoSyncOnCopy(enabled)
        reloadSettings()
    }

    fun updateManualText(value: String) {
        _extras.update { it.copy(manualText = value) }
    }

    fun updateClipboardPreview(text: String?) {
        _extras.update { it.copy(clipboardPreview = text) }
    }

    fun clearFeedback() {
        _extras.update { it.copy(feedbackMessage = null) }
    }

    fun refreshAllBluetoothState() {
        HidKeyboardController.refreshState()
        BleClipboardClient.refreshState()
        reloadSettings()
    }

    // --- BLE Mac Clipboard (Cmd+V) actions ---

    fun connectBleMac() {
        BleClipboardClient.connectAsync { ok ->
            if (!ok) {
                val err = bleState.value.lastError ?: "Could not connect to Mac BLE receiver."
                _extras.update { it.copy(feedbackMessage = err) }
            }
        }
    }

    fun disconnectBleMac() {
        BleClipboardClient.disconnect()
    }

    fun sendToMacClipboard(text: String) {
        if (text.isBlank()) {
            _extras.update { it.copy(feedbackMessage = "Nothing to send.") }
            return
        }
        viewModelScope.launch {
            when (val result = BleClipboardClient.sendText(text)) {
                is BleSendResult.Success -> {
                    _extras.update {
                        it.copy(feedbackMessage = "Copied ${result.charCount} chars to ${result.macName} — press Cmd+V")
                    }
                }
                is BleSendResult.Failure -> {
                    _extras.update { it.copy(feedbackMessage = result.reason) }
                }
            }
        }
    }

    // --- HID Keyboard actions ---

    fun selectHidDevice(address: String) {
        HidKeyboardController.selectDevice(address)
        reloadSettings()
    }

    fun connectSelectedHid() {
        val address = hidState.value.selectedAddress
        if (address == null) {
            _extras.update { it.copy(feedbackMessage = "Select a paired Mac first.") }
            return
        }
        HidKeyboardController.connect(address)
    }

    fun disconnectHid() {
        HidKeyboardController.disconnect(stopForegroundService = true)
    }

    fun setPressEnterAfterTyping(enabled: Boolean) {
        HidKeyboardController.setPressEnterAfterTyping(enabled)
        reloadSettings()
    }

    fun setTrimWhitespace(enabled: Boolean) {
        HidKeyboardController.setTrimWhitespace(enabled)
        reloadSettings()
    }

    fun typeTextHid(text: String) {
        if (text.isBlank()) {
            _extras.update { it.copy(feedbackMessage = "Nothing to type.") }
            return
        }
        viewModelScope.launch {
            when (val result = HidKeyboardController.typeText(text, autoConnect = true)) {
                is TypeResult.Success -> {
                    val skipped = if (result.skippedCount > 0) " (${result.skippedCount} skipped)" else ""
                    _extras.update {
                        it.copy(feedbackMessage = "Typed ${result.typedCount} keys to ${result.hostName}$skipped")
                    }
                }
                is TypeResult.Failure -> {
                    _extras.update { it.copy(feedbackMessage = result.reason) }
                }
            }
        }
    }
}
