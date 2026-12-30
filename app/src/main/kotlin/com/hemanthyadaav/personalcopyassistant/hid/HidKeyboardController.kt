package com.hemanthyadaav.personalcopyassistant.hid

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import com.hemanthyadaav.personalcopyassistant.data.UserSettings
import com.hemanthyadaav.personalcopyassistant.tile.TypeClipboardTileService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors

data class PairedHost(
    val address: String,
    val name: String,
    val isComputer: Boolean,
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val deviceName: String, val deviceAddress: String) : ConnectionState
    data class Connected(val deviceName: String, val deviceAddress: String) : ConnectionState
}

data class HidUiState(
    val isBluetoothSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val isServiceReady: Boolean = false,
    val isRegistered: Boolean = false,
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val bondedDevices: List<PairedHost> = emptyList(),
    val selectedAddress: String? = null,
    val settings: UserSettings = UserSettings(),
    val isTyping: Boolean = false,
    val statusMessage: String = "Pair your Mac via Bluetooth, then connect.",
    val lastError: String? = null,
)

sealed interface TypeResult {
    data class Success(val typedCount: Int, val skippedCount: Int, val hostName: String) : TypeResult
    data class Failure(val reason: String) : TypeResult
}

object HidKeyboardController {
    private const val TAG = "HidKeyboardController"
    private const val KEY_HOLD_MS = 16L
    private const val INTER_KEY_DELAY_MS = 20L
    private const val REGISTER_TIMEOUT_MS = 4000L
    private const val CONNECT_TIMEOUT_MS = 6000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val callbackExecutor = Executors.newSingleThreadExecutor()
    private val typingMutex = Mutex()

    private lateinit var appContext: Context
    private lateinit var prefs: AppPreferences
    private var initialized = false

    private var bluetoothAdapter: BluetoothAdapter? = null
    @Volatile
    private var hidDevice: BluetoothHidDevice? = null
    @Volatile
    private var isBindingProfile: Boolean = false
    @Volatile
    private var isRegistering: Boolean = false
    @Volatile
    private var connectedDevice: BluetoothDevice? = null
    @Volatile
    private var pendingConnectAddress: String? = null
    @Volatile
    private var registerDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var connectDeferred: CompletableDeferred<Boolean>? = null

    private val _state = MutableStateFlow(HidUiState())
    val state: StateFlow<HidUiState> = _state.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            prefs = AppPreferences(appContext)
            val btManager = appContext.getSystemService(BluetoothManager::class.java)
            bluetoothAdapter = btManager?.adapter
            val saved = prefs.load()
            _state.update {
                it.copy(
                    isBluetoothSupported = bluetoothAdapter != null,
                    settings = saved,
                    selectedAddress = saved.lastDeviceAddress,
                )
            }
            initialized = true
        }
        refreshState()
    }

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasBluetoothAdvertisePermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun refreshState() {
        if (!initialized) return
        val adapter = bluetoothAdapter
        val hasPerm = hasBluetoothConnectPermission(appContext)
        val btEnabled = adapter?.isEnabled == true
        val saved = prefs.load()

        val bonded = if (hasPerm && btEnabled) {
            runCatching {
                adapter?.bondedDevices.orEmpty().map { device ->
                    val majorClass = device.bluetoothClass?.majorDeviceClass
                    PairedHost(
                        address = device.address,
                        name = device.name?.takeIf { it.isNotBlank() } ?: device.address,
                        isComputer = majorClass == BluetoothClass.Device.Major.COMPUTER,
                    )
                }.sortedWith(
                    compareByDescending<PairedHost> { it.address == saved.lastDeviceAddress }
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
                isBluetoothSupported = adapter != null,
                isBluetoothEnabled = btEnabled,
                hasBluetoothPermission = hasPerm,
                bondedDevices = bonded,
                selectedAddress = currentSelected,
                settings = saved,
            )
        }

        if (hasPerm && btEnabled) {
            if (hidDevice == null) {
                bindHidProfile()
            } else if (!_state.value.isRegistered && !isRegistering) {
                registerHidApp()
            }
        }
        requestTileRefresh()
    }

    fun selectDevice(address: String) {
        val deviceName = _state.value.bondedDevices.firstOrNull { it.address == address }?.name ?: address
        prefs.saveLastDevice(address, deviceName)
        _state.update {
            it.copy(
                selectedAddress = address,
                settings = prefs.load(),
                lastError = null,
            )
        }
    }

    fun setPressEnterAfterTyping(enabled: Boolean) {
        prefs.setPressEnterAfterTyping(enabled)
        _state.update { it.copy(settings = prefs.load()) }
    }

    fun setTrimWhitespace(enabled: Boolean) {
        prefs.setTrimWhitespace(enabled)
        _state.update { it.copy(settings = prefs.load()) }
    }

    @SuppressLint("MissingPermission")
    fun bindHidProfile() {
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled || !hasBluetoothConnectPermission(appContext)) return
        if (hidDevice != null) {
            if (!_state.value.isRegistered && !isRegistering) {
                registerHidApp()
            }
            return
        }
        if (isBindingProfile) return
        isBindingProfile = true
        Log.d(TAG, "Requesting HID_DEVICE profile proxy")
        val ok = adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.HID_DEVICE)
        if (!ok) {
            isBindingProfile = false
            _state.update {
                it.copy(
                    lastError = "Bluetooth HID Device profile unavailable on this phone.",
                    statusMessage = "Could not bind HID profile.",
                )
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            isBindingProfile = false
            Log.d(TAG, "HID_DEVICE profile proxy connected")
            hidDevice = proxy as BluetoothHidDevice
            _state.update {
                it.copy(
                    isServiceReady = true,
                    lastError = null,
                    statusMessage = "Registering phone as Bluetooth keyboard…",
                )
            }
            registerHidApp()
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            isBindingProfile = false
            isRegistering = false
            Log.d(TAG, "HID_DEVICE profile proxy disconnected")
            hidDevice = null
            connectedDevice = null
            _state.update {
                it.copy(
                    isServiceReady = false,
                    isRegistered = false,
                    connectionState = ConnectionState.Disconnected,
                    statusMessage = "Bluetooth HID service disconnected.",
                )
            }
            requestTileRefresh()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerHidApp() {
        val hid = hidDevice ?: return
        if (!hasBluetoothConnectPermission(appContext)) return
        if (isRegistering || _state.value.isRegistered) return
        isRegistering = true

        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Copy Assistant",
            "Bluetooth Keyboard for OTPs",
            "PersonalCopyAssistant",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            HidDescriptors.KEYBOARD_REPORT_DESCRIPTOR,
        )

        val deferred = CompletableDeferred<Boolean>()
        registerDeferred = deferred

        val initiated = runCatching {
            hid.registerApp(sdp, null, null, callbackExecutor, hidCallback)
        }.getOrElse { err ->
            Log.e(TAG, "registerApp threw", err)
            false
        }

        if (!initiated) {
            isRegistering = false
            deferred.complete(false)
            _state.update {
                it.copy(
                    isRegistered = false,
                    lastError = "Failed to register Bluetooth HID keyboard app.",
                    statusMessage = "HID registration failed.",
                )
            }
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        @SuppressLint("MissingPermission")
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            isRegistering = false
            Log.d(TAG, "onAppStatusChanged: registered=$registered plugged=${pluggedDevice?.address}")
            registerDeferred?.complete(registered)
            _state.update {
                it.copy(
                    isRegistered = registered,
                    lastError = if (registered) null else "HID keyboard registration ended.",
                    statusMessage = if (registered) {
                        "Ready as Bluetooth keyboard. Select your Mac and Connect."
                    } else {
                        "HID keyboard unregistered."
                    },
                )
            }

            if (registered) {
                val targetAddress = pendingConnectAddress
                if (targetAddress != null) {
                    pendingConnectAddress = null
                    connectInternal(targetAddress)
                } else if (pluggedDevice != null) {
                    val state = runCatching { hidDevice?.getConnectionState(pluggedDevice) }.getOrNull()
                    if (state == BluetoothProfile.STATE_CONNECTED) {
                        onHostConnected(pluggedDevice)
                    }
                }
            }
            requestTileRefresh()
        }

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            val name = device?.name?.takeIf { it.isNotBlank() } ?: device?.address ?: "Mac"
            val address = device?.address.orEmpty()
            Log.d(TAG, "onConnectionStateChanged: device=$name ($address) state=$state")
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    if (device != null) {
                        onHostConnected(device)
                    }
                    connectDeferred?.complete(true)
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.Connecting(name, address),
                            statusMessage = "Connecting to $name…",
                            lastError = null,
                        )
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedDevice?.address == device?.address || device == null) {
                        connectedDevice = null
                    }
                    connectDeferred?.complete(false)
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.Disconnected,
                            statusMessage = "Disconnected from $name.",
                        )
                    }
                }
                BluetoothProfile.STATE_DISCONNECTING -> {
                    _state.update {
                        it.copy(statusMessage = "Disconnecting from $name…")
                    }
                }
            }
            requestTileRefresh()
        }

        @SuppressLint("MissingPermission")
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            Log.d(TAG, "onGetReport: type=$type id=$id bufferSize=$bufferSize")
            val hid = hidDevice ?: return
            runCatching {
                if (type == BluetoothHidDevice.REPORT_TYPE_INPUT &&
                    id == HidDescriptors.KEYBOARD_REPORT_ID.toByte()
                ) {
                    hid.replyReport(device, type, id, HidDescriptors.EMPTY_REPORT)
                } else {
                    hid.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                }
            }.onFailure { Log.w(TAG, "onGetReport reply failed", it) }
        }

        @SuppressLint("MissingPermission")
        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            Log.d(TAG, "onSetReport: type=$type id=$id len=${data.size}")
            runCatching {
                hidDevice?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            }.onFailure { Log.w(TAG, "onSetReport handshake failed", it) }
        }

        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            Log.d(TAG, "onSetProtocol: protocol=$protocol")
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            Log.d(TAG, "onVirtualCableUnplug: ${device.address}")
            connectedDevice = null
            _state.update {
                it.copy(
                    connectionState = ConnectionState.Disconnected,
                    statusMessage = "Host unplugged virtual cable. Reconnect or re-pair from macOS.",
                )
            }
            requestTileRefresh()
        }
    }

    @SuppressLint("MissingPermission")
    private fun onHostConnected(device: BluetoothDevice) {
        connectedDevice = device
        val name = device.name?.takeIf { it.isNotBlank() } ?: device.address
        prefs.saveLastDevice(device.address, name)
        _state.update {
            it.copy(
                connectionState = ConnectionState.Connected(name, device.address),
                selectedAddress = device.address,
                settings = prefs.load(),
                statusMessage = "Connected to $name — ready to type.",
                lastError = null,
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        if (!initialized) return
        if (!hasBluetoothConnectPermission(appContext)) {
            _state.update { it.copy(lastError = "Bluetooth permission is required.") }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _state.update { it.copy(lastError = "Turn on Bluetooth first.") }
            return
        }

        selectDevice(address)
        HidKeyboardService.start(appContext)

        if (hidDevice == null) {
            pendingConnectAddress = address
            bindHidProfile()
            return
        }
        if (!_state.value.isRegistered) {
            pendingConnectAddress = address
            registerHidApp()
            return
        }

        connectInternal(address)
    }

    @SuppressLint("MissingPermission")
    private fun connectInternal(address: String) {
        val hid = hidDevice ?: return
        val adapter = bluetoothAdapter ?: return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            _state.update { it.copy(lastError = "Invalid Bluetooth device address.") }
            return
        }
        val name = device.name?.takeIf { it.isNotBlank() } ?: address

        // Disconnect another host first if connected to a different Mac
        val current = connectedDevice
        if (current != null && current.address != address) {
            runCatching { hid.disconnect(current) }
        }
        if (current != null && current.address == address) {
            onHostConnected(current)
            return
        }

        _state.update {
            it.copy(
                connectionState = ConnectionState.Connecting(name, address),
                statusMessage = "Connecting to $name…",
                lastError = null,
            )
        }

        val deferred = CompletableDeferred<Boolean>()
        connectDeferred = deferred

        val ok = runCatching { hid.connect(device) }.getOrElse { err ->
            Log.e(TAG, "hid.connect threw", err)
            false
        }
        if (!ok) {
            deferred.complete(false)
            _state.update {
                it.copy(
                    connectionState = ConnectionState.Disconnected,
                    lastError = "Could not connect to $name. Make sure Bluetooth is on and $name is awake & paired.",
                    statusMessage = "Connection to $name failed.",
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect(stopForegroundService: Boolean = false) {
        val hid = hidDevice
        val device = connectedDevice
        if (hid != null && device != null && hasBluetoothConnectPermission(appContext)) {
            runCatching { hid.disconnect(device) }
        }
        connectedDevice = null
        _state.update {
            it.copy(
                connectionState = ConnectionState.Disconnected,
                statusMessage = "Disconnected.",
            )
        }
        if (stopForegroundService) {
            HidKeyboardService.stop(appContext)
        }
        requestTileRefresh()
    }

    @SuppressLint("MissingPermission")
    fun shutdown() {
        val hid = hidDevice
        if (hid != null && hasBluetoothConnectPermission(appContext)) {
            connectedDevice?.let { runCatching { hid.disconnect(it) } }
            runCatching { hid.unregisterApp() }
            runCatching { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) }
        }
        hidDevice = null
        isBindingProfile = false
        isRegistering = false
        connectedDevice = null
        pendingConnectAddress = null
        _state.update {
            it.copy(
                isServiceReady = false,
                isRegistered = false,
                connectionState = ConnectionState.Disconnected,
                statusMessage = "HID service stopped.",
            )
        }
        requestTileRefresh()
    }

    @SuppressLint("MissingPermission")
    suspend fun typeText(rawText: String, autoConnect: Boolean = true): TypeResult {
        if (!initialized) return TypeResult.Failure("App not initialized.")
        if (!hasBluetoothConnectPermission(appContext)) {
            return TypeResult.Failure("Grant Bluetooth permission in Personal Copy Assistant first.")
        }
        if (bluetoothAdapter?.isEnabled != true) {
            return TypeResult.Failure("Bluetooth is turned off.")
        }

        val currentSettings = prefs.load()
        val encoded = HidKeyMap.encode(
            rawText = rawText,
            trimWhitespace = currentSettings.trimWhitespace,
            appendEnter = currentSettings.pressEnterAfterTyping,
        )
        if (encoded.strokes.isEmpty()) {
            return TypeResult.Failure("No typeable ASCII text found.")
        }

        return typingMutex.withLock {
            var device = connectedDevice
            if (device == null && autoConnect) {
                val targetAddress = _state.value.selectedAddress ?: currentSettings.lastDeviceAddress
                if (targetAddress == null) {
                    return@withLock TypeResult.Failure("No Mac selected. Open Personal Copy Assistant to pick your Mac.")
                }
                val connected = ensureConnected(targetAddress)
                if (!connected) {
                    return@withLock TypeResult.Failure("Could not connect to your Mac. Make sure it's awake & Bluetooth is on.")
                }
                device = connectedDevice
            }

            val targetDevice = device
                ?: return@withLock TypeResult.Failure("Not connected to a Mac.")
            val hid = hidDevice
                ?: return@withLock TypeResult.Failure("Bluetooth HID service not ready.")

            val hostName = targetDevice.name?.takeIf { it.isNotBlank() } ?: targetDevice.address
            _state.update {
                it.copy(
                    isTyping = true,
                    statusMessage = "Typing ${encoded.strokes.size} keys to $hostName…",
                    lastError = null,
                )
            }

            var sentAll = true
            try {
                // Brief settle delay if we just connected so macOS doesn't drop the first keystroke
                for (stroke in encoded.strokes) {
                    val downOk = hid.sendReport(
                        targetDevice,
                        HidDescriptors.KEYBOARD_REPORT_ID,
                        stroke.toReport(),
                    )
                    if (!downOk) {
                        sentAll = false
                        break
                    }
                    delay(KEY_HOLD_MS)
                    val upOk = hid.sendReport(
                        targetDevice,
                        HidDescriptors.KEYBOARD_REPORT_ID,
                        HidDescriptors.EMPTY_REPORT,
                    )
                    if (!upOk) {
                        sentAll = false
                        break
                    }
                    delay(INTER_KEY_DELAY_MS)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error sending HID reports", e)
                sentAll = false
            } finally {
                // Always guarantee all keys/modifiers are released so nothing gets stuck on macOS
                runCatching {
                    hid.sendReport(
                        targetDevice,
                        HidDescriptors.KEYBOARD_REPORT_ID,
                        HidDescriptors.EMPTY_REPORT,
                    )
                }
                _state.update { it.copy(isTyping = false) }
            }

            if (!sentAll) {
                val msg = "Typing interrupted — check Bluetooth connection to $hostName."
                _state.update { it.copy(lastError = msg, statusMessage = msg) }
                TypeResult.Failure(msg)
            } else {
                val suffix = if (encoded.skippedCount > 0) " (${encoded.skippedCount} non-ASCII skipped)" else ""
                val msg = "Typed ${encoded.strokes.size} keys to $hostName$suffix."
                _state.update { it.copy(statusMessage = msg, lastError = null) }
                TypeResult.Success(encoded.strokes.size, encoded.skippedCount, hostName)
            }
        }
    }

    fun typeTextAsync(
        rawText: String,
        autoConnect: Boolean = true,
        onComplete: (TypeResult) -> Unit = {},
    ) {
        scope.launch {
            val result = typeText(rawText, autoConnect = autoConnect)
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onComplete(result)
            }
        }
    }

    private suspend fun ensureConnected(address: String): Boolean {
        if (connectedDevice?.address == address) return true

        HidKeyboardService.start(appContext)
        if (!_state.value.isRegistered) {
            if (hidDevice == null) {
                val waitReg = CompletableDeferred<Boolean>()
                registerDeferred = waitReg
                bindHidProfile()
                val registered = withTimeoutOrNull(REGISTER_TIMEOUT_MS) { waitReg.await() } == true
                if (!registered) return false
            } else {
                registerHidApp()
                val registered = withTimeoutOrNull(REGISTER_TIMEOUT_MS) {
                    registerDeferred?.await() ?: false
                } == true
                if (!registered) return false
            }
        }

        connectInternal(address)
        val ok = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            connectDeferred?.await() ?: false
        } == true
        if (ok) {
            // Give macOS ~350ms to finish enumerating the freshly connected HID keyboard
            delay(350L)
        }
        return ok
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
