package com.hemanthyadaav.personalcopyassistant.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hemanthyadaav.personalcopyassistant.auto.ClipboardAutoSyncService
import com.hemanthyadaav.personalcopyassistant.bt.BtClipboardClient
import com.hemanthyadaav.personalcopyassistant.bt.BtSendResult
import com.hemanthyadaav.personalcopyassistant.bt.BtUiState
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import com.hemanthyadaav.personalcopyassistant.data.UserSettings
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

    val btState: StateFlow<BtUiState> = BtClipboardClient.state
    val isAutoSyncServiceRunning: StateFlow<Boolean> = ClipboardAutoSyncService.isRunning

    private val _extras = MutableStateFlow(MainScreenExtras(settings = prefs.load()))
    val extras: StateFlow<MainScreenExtras> = _extras.asStateFlow()

    fun reloadSettings() {
        _extras.update { it.copy(settings = prefs.load()) }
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

    fun refreshBluetoothState() {
        BtClipboardClient.refreshState()
        reloadSettings()
    }

    fun selectDevice(address: String) {
        BtClipboardClient.selectDevice(address)
        reloadSettings()
    }

    fun connectMac() {
        BtClipboardClient.connectAsync { ok ->
            if (!ok) {
                val err = btState.value.lastError ?: "Could not connect to Mac."
                _extras.update { it.copy(feedbackMessage = err) }
            }
        }
    }

    fun disconnectMac() {
        BtClipboardClient.disconnect()
    }

    fun sendToMacClipboard(text: String) {
        if (text.isBlank()) {
            _extras.update { it.copy(feedbackMessage = "Nothing to send.") }
            return
        }
        viewModelScope.launch {
            when (val result = BtClipboardClient.sendText(text)) {
                is BtSendResult.Success -> {
                    _extras.update {
                        it.copy(feedbackMessage = "Copied ${result.charCount} chars to ${result.macName} — press Cmd+V")
                    }
                }
                is BtSendResult.Failure -> {
                    _extras.update { it.copy(feedbackMessage = result.reason) }
                }
            }
        }
    }
}
