package com.hemanthyadaav.personalcopyassistant.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

sealed interface BleConnectionState {
    data object Disconnected : BleConnectionState
    data object Scanning : BleConnectionState
    data class Connecting(val macName: String) : BleConnectionState
    data class Connected(val macName: String, val macAddress: String) : BleConnectionState
}

data class BleUiState(
    val hasScanPermission: Boolean = true,
    val hasConnectPermission: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val connectionState: BleConnectionState = BleConnectionState.Disconnected,
    val isSending: Boolean = false,
    val statusMessage: String = "Open Personal Copy Receiver on your Mac, enter the 6-digit PIN, then tap Connect.",
    val lastSyncedSummary: String? = null,
    val lastError: String? = null,
)

sealed interface BleSendResult {
    data class Success(val charCount: Int, val macName: String) : BleSendResult
    data class Failure(val reason: String) : BleSendResult
}

/**
 * Bluetooth Classic RFCOMM clipboard client targeting Personal Copy Receiver on macOS.
 * Uses the existing paired Bluetooth link (no BLE MIC/LTK issues, no 20-byte MTU limits,
 * instant full-UTF-8 delivery straight into Mac Cmd+V).
 */
object BleClipboardClient {
    private const val TAG = "BtClipboardClient"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()

    private lateinit var appContext: Context
    private lateinit var prefs: AppPreferences
    private var initialized = false
    private var bluetoothAdapter: BluetoothAdapter? = null

    @Volatile
    private var activeSocket: BluetoothSocket? = null
    @Volatile
    private var connectedMacName: String = "Mac"
    @Volatile
    private var connectedMacAddress: String = ""

    private val _state = MutableStateFlow(BleUiState())
    val state: StateFlow<BleUiState> = _state.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            prefs = AppPreferences(appContext)
            bluetoothAdapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter
            initialized = true
        }
        refreshState()
    }

    fun hasBlePermissions(context: Context): Boolean = hasConnectPermission(context)

    fun hasScanPermission(context: Context): Boolean = true

    fun hasConnectPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun refreshState() {
        if (!initialized) return
        _state.update {
            it.copy(
                hasScanPermission = true,
                hasConnectPermission = hasConnectPermission(appContext),
                isBluetoothEnabled = bluetoothAdapter?.isEnabled == true,
            )
        }
    }

    fun connectAsync(onDone: (Boolean) -> Unit = {}) {
        scope.launch {
            val ok = ioMutex.withLock { ensureConnectedLocked() }
            withContext(Dispatchers.Main) { onDone(ok) }
        }
    }

    fun sendTextAsync(text: String, onComplete: (BleSendResult) -> Unit = {}) {
        scope.launch {
            val result = sendText(text)
            withContext(Dispatchers.Main) { onComplete(result) }
        }
    }

    fun disconnect() {
        scope.launch {
            ioMutex.withLock {
                closeSocketLocked()
                _state.update {
                    it.copy(
                        connectionState = BleConnectionState.Disconnected,
                        statusMessage = "Disconnected from Mac.",
                        lastError = null,
                    )
                }
            }
        }
    }

    suspend fun sendText(text: String): BleSendResult = withContext(Dispatchers.IO) {
        if (!initialized) return@withContext BleSendResult.Failure("App not initialized.")
        if (!hasConnectPermission(appContext)) {
            return@withContext BleSendResult.Failure("Grant Nearby Devices permission first.")
        }
        if (bluetoothAdapter?.isEnabled != true) {
            return@withContext BleSendResult.Failure("Turn on Bluetooth first.")
        }
        if (text.isEmpty()) {
            return@withContext BleSendResult.Failure("Clipboard is empty.")
        }

        val pin = prefs.load().blePairingPin.trim()
        if (pin.length != 6) {
            val msg = "Enter the 6-digit Pairing PIN shown in your Mac menu bar."
            _state.update { it.copy(lastError = msg, statusMessage = msg) }
            return@withContext BleSendResult.Failure(msg)
        }

        ioMutex.withLock {
            if (!ensureConnectedLocked()) {
                val msg = _state.value.lastError
                    ?: "Could not reach Personal Copy Receiver on your Mac."
                return@withLock BleSendResult.Failure(msg)
            }

            val first = writeFrameLocked(pin, text)
            if (first is BleSendResult.Success) return@withLock first
            if ((first as BleSendResult.Failure).reason.contains("PIN", ignoreCase = true)) {
                return@withLock first
            }

            // Reconnect once if a stale RFCOMM socket dropped
            Log.w(TAG, "First RFCOMM write failed (${first.reason}); reconnecting once")
            closeSocketLocked()
            if (!ensureConnectedLocked()) {
                return@withLock first
            }
            writeFrameLocked(pin, text)
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveTargetMac(): BluetoothDevice? {
        val adapter = bluetoothAdapter ?: return null
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptyList())
        if (bonded.isEmpty()) return null

        val savedAddr = prefs.load().lastDeviceAddress
        if (savedAddr != null) {
            bonded.firstOrNull { it.address == savedAddr }?.let { return it }
        }
        return bonded.firstOrNull {
            it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER
        } ?: bonded.firstOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun ensureConnectedLocked(): Boolean {
        val existing = activeSocket
        if (existing != null && existing.isConnected) {
            return true
        }
        closeSocketLocked()

        if (!hasConnectPermission(appContext) || bluetoothAdapter?.isEnabled != true) {
            _state.update { it.copy(lastError = "Bluetooth or Nearby Devices permission missing.") }
            return false
        }

        val target = resolveTargetMac()
        if (target == null) {
            val msg = "No paired Mac found. Pair your phone with your Mac in Bluetooth Settings first."
            _state.update {
                it.copy(
                    connectionState = BleConnectionState.Disconnected,
                    statusMessage = msg,
                    lastError = msg,
                )
            }
            return false
        }

        val name = target.name?.takeIf { it.isNotBlank() } ?: target.address
        connectedMacName = name
        connectedMacAddress = target.address

        _state.update {
            it.copy(
                connectionState = BleConnectionState.Connecting(name),
                statusMessage = "Connecting to $name…",
                lastError = null,
            )
        }

        return try {
            Log.d(TAG, "Opening RFCOMM socket to $name (${target.address}) UUID=${BleClipboardProtocol.SERVICE_UUID}")
            val socket = target.createRfcommSocketToServiceRecord(BleClipboardProtocol.SERVICE_UUID)
            socket.connect()
            activeSocket = socket
            prefs.saveLastDevice(target.address, name)
            Log.d(TAG, "RFCOMM connected to $name!")
            _state.update {
                it.copy(
                    connectionState = BleConnectionState.Connected(name, target.address),
                    statusMessage = "Connected to $name — ready for Cmd+V!",
                    lastError = null,
                )
            }
            true
        } catch (e: IOException) {
            Log.w(TAG, "RFCOMM connect failed to $name", e)
            closeSocketLocked()
            val msg = "Could not connect to $name. Make sure Personal Copy Receiver is running in your Mac's menu bar."
            _state.update {
                it.copy(
                    connectionState = BleConnectionState.Disconnected,
                    statusMessage = msg,
                    lastError = msg,
                )
            }
            false
        }
    }

    private fun writeFrameLocked(pin: String, text: String): BleSendResult {
        val socket = activeSocket ?: return BleSendResult.Failure("Not connected to Mac.")
        val frame = BleClipboardProtocol.encodeFrame(pin, text)

        _state.update {
            it.copy(
                isSending = true,
                statusMessage = "Sending ${text.length} chars to $connectedMacName…",
                lastError = null,
            )
        }

        return try {
            val out = socket.outputStream
            out.write(frame)
            out.flush()

            val ack = socket.inputStream.read()
            when (ack) {
                BleClipboardProtocol.ACK_OK -> {
                    val summary = "Copied ${text.length} chars to $connectedMacName — press Cmd+V"
                    _state.update {
                        it.copy(
                            statusMessage = summary,
                            lastSyncedSummary = summary,
                            lastError = null,
                        )
                    }
                    BleSendResult.Success(text.length, connectedMacName)
                }
                BleClipboardProtocol.ACK_WRONG_PIN -> {
                    val msg = "Wrong Pairing PIN — check the 6-digit PIN in your Mac menu bar."
                    _state.update { it.copy(lastError = msg, statusMessage = msg) }
                    BleSendResult.Failure(msg)
                }
                else -> {
                    val msg = "Mac rejected clipboard payload (ack=$ack)."
                    _state.update { it.copy(lastError = msg, statusMessage = msg) }
                    BleSendResult.Failure(msg)
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "RFCOMM write/read error", e)
            closeSocketLocked()
            val msg = "Bluetooth connection dropped while sending."
            _state.update {
                it.copy(
                    connectionState = BleConnectionState.Disconnected,
                    lastError = msg,
                    statusMessage = msg,
                )
            }
            BleSendResult.Failure(msg)
        } finally {
            _state.update { it.copy(isSending = false) }
        }
    }

    private fun closeSocketLocked() {
        val s = activeSocket
        activeSocket = null
        if (s != null) {
            runCatching { s.close() }
        }
    }
}
