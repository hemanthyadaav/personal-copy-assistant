package com.hemanthyadaav.personalcopyassistant.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import com.hemanthyadaav.personalcopyassistant.tile.TypeClipboardTileService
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

data class PairedMac(
    val address: String,
    val name: String,
    val isComputer: Boolean,
)

sealed interface BtConnectionState {
    data object Disconnected : BtConnectionState
    data class Connecting(val macName: String) : BtConnectionState
    data class Connected(val macName: String, val macAddress: String) : BtConnectionState
}

data class BtUiState(
    val hasConnectPermission: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val connectionState: BtConnectionState = BtConnectionState.Disconnected,
    val bondedDevices: List<PairedMac> = emptyList(),
    val selectedAddress: String? = null,
    val isSending: Boolean = false,
    val statusMessage: String = "Open Personal Copy Receiver on your Mac, then tap Connect.",
    val lastSyncedSummary: String? = null,
    val lastError: String? = null,
)

sealed interface BtSendResult {
    data class Success(val charCount: Int, val macName: String) : BtSendResult
    data class Failure(val reason: String) : BtSendResult
}

/**
 * Zero-config Bluetooth Classic RFCOMM clipboard client targeting Personal Copy Receiver on macOS.
 * Security is enforced by OS-level Bluetooth pairing and AES-CCM link encryption.
 */
object BtClipboardClient {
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

    private val _state = MutableStateFlow(BtUiState())
    val state: StateFlow<BtUiState> = _state.asStateFlow()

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

    fun hasConnectPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun refreshState() {
        if (!initialized) return
        val hasPerm = hasConnectPermission(appContext)
        val btEnabled = bluetoothAdapter?.isEnabled == true
        val saved = prefs.load()

        val bonded = if (hasPerm && btEnabled) {
            runCatching {
                bluetoothAdapter?.bondedDevices.orEmpty().map { device ->
                    val majorClass = device.bluetoothClass?.majorDeviceClass
                    PairedMac(
                        address = device.address,
                        name = device.name?.takeIf { it.isNotBlank() } ?: device.address,
                        isComputer = majorClass == BluetoothClass.Device.Major.COMPUTER,
                    )
                }.sortedWith(
                    compareByDescending<PairedMac> { it.address == saved.lastDeviceAddress }
                        .thenByDescending { it.isComputer }
                        .thenBy { it.name.lowercase() }
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val currentSelected = _state.value.selectedAddress
            ?.takeIf { addr -> bonded.any { it.address == addr } }
            ?: saved.lastDeviceAddress?.takeIf { addr -> bonded.any { it.address == addr } }
            ?: bonded.firstOrNull { it.isComputer }?.address
            ?: bonded.firstOrNull()?.address

        _state.update {
            it.copy(
                hasConnectPermission = hasPerm,
                isBluetoothEnabled = btEnabled,
                bondedDevices = bonded,
                selectedAddress = currentSelected,
            )
        }
        requestTileRefresh()
    }

    fun selectDevice(address: String) {
        val name = _state.value.bondedDevices.firstOrNull { it.address == address }?.name ?: address
        prefs.saveLastDevice(address, name)
        if (connectedMacAddress.isNotEmpty() && connectedMacAddress != address) {
            disconnect()
        }
        _state.update {
            it.copy(
                selectedAddress = address,
                lastError = null,
            )
        }
    }

    fun connectAsync(onDone: (Boolean) -> Unit = {}) {
        scope.launch {
            val ok = ioMutex.withLock { ensureConnectedLocked() }
            withContext(Dispatchers.Main) { onDone(ok) }
        }
    }

    fun sendTextAsync(text: String, onComplete: (BtSendResult) -> Unit = {}) {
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
                        connectionState = BtConnectionState.Disconnected,
                        statusMessage = "Disconnected from Mac.",
                        lastError = null,
                    )
                }
                requestTileRefresh()
            }
        }
    }

    suspend fun sendText(text: String): BtSendResult = withContext(Dispatchers.IO) {
        if (!initialized) return@withContext BtSendResult.Failure("App not initialized.")
        if (!hasConnectPermission(appContext)) {
            return@withContext BtSendResult.Failure("Grant Nearby Devices permission first.")
        }
        if (bluetoothAdapter?.isEnabled != true) {
            return@withContext BtSendResult.Failure("Turn on Bluetooth first.")
        }
        if (text.isEmpty()) {
            return@withContext BtSendResult.Failure("Clipboard is empty.")
        }

        ioMutex.withLock {
            if (!ensureConnectedLocked()) {
                val msg = _state.value.lastError
                    ?: "Could not reach Personal Copy Receiver on your Mac."
                return@withLock BtSendResult.Failure(msg)
            }

            val first = writeFrameLocked(text)
            if (first is BtSendResult.Success) return@withLock first

            // Reconnect once if a stale RFCOMM socket dropped
            Log.w(TAG, "First RFCOMM write failed (${(first as BtSendResult.Failure).reason}); reconnecting once")
            closeSocketLocked()
            if (!ensureConnectedLocked()) {
                return@withLock first
            }
            writeFrameLocked(text)
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveTargetMac(): BluetoothDevice? {
        val adapter = bluetoothAdapter ?: return null
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptyList())
        if (bonded.isEmpty()) return null

        val preferred = _state.value.selectedAddress ?: prefs.load().lastDeviceAddress
        if (preferred != null) {
            bonded.firstOrNull { it.address == preferred }?.let { return it }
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
                    connectionState = BtConnectionState.Disconnected,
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
                connectionState = BtConnectionState.Connecting(name),
                statusMessage = "Connecting to $name…",
                lastError = null,
            )
        }

        return try {
            Log.d(TAG, "Opening RFCOMM socket to $name (${target.address}) UUID=${BtClipboardProtocol.SERVICE_UUID}")
            val socket = target.createRfcommSocketToServiceRecord(BtClipboardProtocol.SERVICE_UUID)
            socket.connect()
            activeSocket = socket
            prefs.saveLastDevice(target.address, name)
            Log.d(TAG, "RFCOMM connected to $name!")
            _state.update {
                it.copy(
                    connectionState = BtConnectionState.Connected(name, target.address),
                    selectedAddress = target.address,
                    statusMessage = "Connected to $name — ready for Cmd+V!",
                    lastError = null,
                )
            }
            requestTileRefresh()
            true
        } catch (e: IOException) {
            Log.w(TAG, "RFCOMM connect failed to $name", e)
            closeSocketLocked()
            val msg = "Could not connect to $name. Make sure Personal Copy Receiver is running in your Mac's menu bar."
            _state.update {
                it.copy(
                    connectionState = BtConnectionState.Disconnected,
                    statusMessage = msg,
                    lastError = msg,
                )
            }
            requestTileRefresh()
            false
        }
    }

    private fun writeFrameLocked(text: String): BtSendResult {
        val socket = activeSocket ?: return BtSendResult.Failure("Not connected to Mac.")
        val frame = BtClipboardProtocol.encodeFrame(text)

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
            if (ack == BtClipboardProtocol.ACK_OK) {
                val summary = "Copied ${text.length} chars to $connectedMacName — press Cmd+V"
                _state.update {
                    it.copy(
                        statusMessage = summary,
                        lastSyncedSummary = summary,
                        lastError = null,
                    )
                }
                BtSendResult.Success(text.length, connectedMacName)
            } else {
                val msg = "Mac rejected clipboard payload (ack=$ack)."
                _state.update { it.copy(lastError = msg, statusMessage = msg) }
                BtSendResult.Failure(msg)
            }
        } catch (e: IOException) {
            Log.w(TAG, "RFCOMM write/read error", e)
            closeSocketLocked()
            val msg = "Bluetooth connection dropped while sending."
            _state.update {
                it.copy(
                    connectionState = BtConnectionState.Disconnected,
                    lastError = msg,
                    statusMessage = msg,
                )
            }
            requestTileRefresh()
            BtSendResult.Failure(msg)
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

    private fun requestTileRefresh() {
        if (!initialized) return
        scope.launch {
            runCatching {
                TileService.requestListeningState(
                    appContext,
                    ComponentName(appContext, TypeClipboardTileService::class.java),
                )
            }
        }
    }
}
