package com.hemanthyadaav.personalcopyassistant.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hemanthyadaav.personalcopyassistant.BuildConfig
import com.hemanthyadaav.personalcopyassistant.ble.BleConnectionState
import com.hemanthyadaav.personalcopyassistant.ble.BleUiState
import com.hemanthyadaav.personalcopyassistant.data.SendMode
import com.hemanthyadaav.personalcopyassistant.hid.ConnectionState
import com.hemanthyadaav.personalcopyassistant.hid.HidUiState
import com.hemanthyadaav.personalcopyassistant.hid.PairedHost

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainScreenViewModel,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onReadClipboard: () -> String?,
) {
    val hidState by viewModel.hidState.collectAsStateWithLifecycle()
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val isAutoSyncRunning by viewModel.isAutoSyncServiceRunning.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(extras.feedbackMessage) {
        val msg = extras.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    val mode = extras.settings.sendMode
    val needsPerms = when (mode) {
        SendMode.BLE_CLIPBOARD -> !bleState.hasScanPermission || !bleState.hasConnectPermission
        SendMode.HID_KEYBOARD -> !hidState.hasBluetoothPermission
    }
    val btOff = !hidState.isBluetoothEnabled

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Personal Copy Assistant",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (mode == SendMode.BLE_CLIPBOARD) {
                                "Mac Clipboard Sync (Cmd+V over BLE)"
                            } else {
                                "Bluetooth HID Keyboard (Zero Mac App)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Mode Switcher
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == SendMode.BLE_CLIPBOARD,
                    onClick = { viewModel.setSendMode(SendMode.BLE_CLIPBOARD) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text("Mac Cmd+V (BLE)", maxLines = 1)
                }
                SegmentedButton(
                    selected = mode == SendMode.HID_KEYBOARD,
                    onClick = { viewModel.setSendMode(SendMode.HID_KEYBOARD) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text("BT Keyboard", maxLines = 1)
                }
            }

            if (needsPerms) {
                ActionNoticeCard(
                    title = "Bluetooth Permissions Needed",
                    body = "Allow Nearby Devices so this phone can scan and send copies to your Mac over Bluetooth.",
                    buttonLabel = "Grant Permissions",
                    onClick = onRequestPermissions,
                )
            } else if (btOff) {
                ActionNoticeCard(
                    title = "Bluetooth Is Off",
                    body = "Turn on Bluetooth to connect to your Mac.",
                    buttonLabel = "Turn On Bluetooth",
                    onClick = onEnableBluetooth,
                )
            }

            if (mode == SendMode.BLE_CLIPBOARD) {
                BleClipboardSection(
                    bleState = bleState,
                    pin = extras.settings.blePairingPin,
                    autoSyncEnabled = extras.settings.autoSyncOnCopy,
                    isAutoSyncServiceRunning = isAutoSyncRunning,
                    clipboardPreview = extras.clipboardPreview,
                    manualText = extras.manualText,
                    onPinChange = viewModel::updateBlePin,
                    onConnect = viewModel::connectBleMac,
                    onDisconnect = viewModel::disconnectBleMac,
                    onAutoSyncToggle = viewModel::setAutoSyncOnCopy,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenAppInfoSettings = onOpenAppInfoSettings,
                    onRefreshClipboard = { viewModel.updateClipboardPreview(onReadClipboard()) },
                    onSendClipboard = {
                        val current = onReadClipboard()
                        viewModel.updateClipboardPreview(current)
                        viewModel.sendToMacClipboard(current.orEmpty())
                    },
                    onManualTextChange = viewModel::updateManualText,
                    onSendManual = { viewModel.sendToMacClipboard(extras.manualText) },
                    onFillSample = { viewModel.updateManualText("123456") },
                )
            } else {
                HidKeyboardSection(
                    hidState = hidState,
                    clipboardPreview = extras.clipboardPreview,
                    manualText = extras.manualText,
                    onConnect = viewModel::connectSelectedHid,
                    onDisconnect = viewModel::disconnectHid,
                    onRefreshClipboard = { viewModel.updateClipboardPreview(onReadClipboard()) },
                    onTypeClipboard = {
                        val current = onReadClipboard()
                        viewModel.updateClipboardPreview(current)
                        viewModel.typeTextHid(current.orEmpty())
                    },
                    onManualTextChange = viewModel::updateManualText,
                    onSendManual = { viewModel.typeTextHid(extras.manualText) },
                    onFillSample = { viewModel.updateManualText("123456") },
                    onSelectDevice = viewModel::selectHidDevice,
                    onRefreshDevices = viewModel::refreshAllBluetoothState,
                    onMakeDiscoverable = onMakeDiscoverable,
                    onOpenBluetoothSettings = onOpenBluetoothSettings,
                    onTrimChange = viewModel::setTrimWhitespace,
                    onPressEnterChange = viewModel::setPressEnterAfterTyping,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BleClipboardSection(
    bleState: BleUiState,
    pin: String,
    autoSyncEnabled: Boolean,
    isAutoSyncServiceRunning: Boolean,
    clipboardPreview: String?,
    manualText: String,
    onPinChange: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onAutoSyncToggle: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onRefreshClipboard: () -> Unit,
    onSendClipboard: () -> Unit,
    onManualTextChange: (String) -> Unit,
    onSendManual: () -> Unit,
    onFillSample: () -> Unit,
) {
    val isConnected = bleState.connectionState is BleConnectionState.Connected
    val isBusy = bleState.connectionState is BleConnectionState.Scanning ||
        bleState.connectionState is BleConnectionState.Connecting

    val containerColor = when {
        isConnected -> MaterialTheme.colorScheme.primaryContainer
        isBusy -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val badgeLabel = when (val conn = bleState.connectionState) {
        is BleConnectionState.Connected -> "BLE CONNECTED • ${conn.macName}"
        is BleConnectionState.Connecting -> "CONNECTING • ${conn.macName}"
        BleConnectionState.Scanning -> "SCANNING FOR MAC…"
        BleConnectionState.Disconnected -> "DISCONNECTED"
    }

    // 1. BLE Connection Status Card
    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                },
            ) {
                Text(
                    text = badgeLabel,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isConnected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            Text(
                text = bleState.lastError ?: bleState.statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = if (bleState.lastError != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isConnected) {
                    OutlinedButton(onClick = onDisconnect) {
                        Text("Disconnect")
                    }
                } else {
                    Button(
                        onClick = onConnect,
                        enabled = !isBusy && bleState.hasScanPermission && bleState.hasConnectPermission && bleState.isBluetoothEnabled,
                    ) {
                        Text(if (isBusy) "Searching…" else "Scan & Connect Mac")
                    }
                }
            }
        }
    }

    // 2. Pairing PIN Card
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Mac Pairing PIN",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Enter the 6-digit PIN shown in Personal Copy Receiver in your Mac's menu bar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = pin,
                onValueChange = onPinChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("6-digit PIN (e.g. 482910)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
    }

    // 3. Auto-Sync Every Copy Card (autosync flavor) or 1-Tap Shortcut Tip (standard flavor)
    if (BuildConfig.AUTO_SYNC_SUPPORTED) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Sync Every Copy",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (isAutoSyncServiceRunning) {
                                "Accessibility service active — copies sync straight to Mac Cmd+V!"
                            } else {
                                "Enable Accessibility Service once so every copy automatically syncs to Mac Cmd+V."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = autoSyncEnabled,
                        onCheckedChange = onAutoSyncToggle,
                    )
                }

                if (!isAutoSyncServiceRunning) {
                    Text(
                        text = "Android 13–15 sideload tip: if Accessibility is restricted, tap Step 1 first → ⋮ (top right) → Allow restricted settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onOpenAppInfoSettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("1. Open App Info (Allow Restricted Settings)")
                    }
                    FilledTonalButton(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("2. Enable Auto-Sync in Accessibility Settings")
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Ready: copy any RSA code or text in any app → press Cmd+V on your Mac.",
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    } else {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "1-Tap Shortcut Tip",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Add the \"Send to Mac\" Quick Settings tile (next to Wi-Fi & Bluetooth) or use Share → Send to Mac to copy text to your Mac clipboard without switching apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    // 4. Manual Clipboard Send Card
    ClipboardActionCard(
        title = "Clipboard → Mac Cmd+V",
        buttonLabel = if (bleState.isSending) "Sending…" else "Send Clipboard to Mac (Cmd+V)",
        enabled = bleState.hasScanPermission && bleState.hasConnectPermission &&
            bleState.isBluetoothEnabled && !bleState.isSending && pin.length == 6,
        clipboardPreview = clipboardPreview,
        onRefreshClipboard = onRefreshClipboard,
        onAction = onSendClipboard,
    )

    // 5. Quick Test Input
    ManualTypeCard(
        title = "Quick Test → Mac Cmd+V",
        buttonLabel = if (bleState.isSending) "Sending…" else "Copy This to Mac (Cmd+V)",
        text = manualText,
        enabled = bleState.hasScanPermission && bleState.hasConnectPermission &&
            bleState.isBluetoothEnabled && !bleState.isSending && pin.length == 6,
        onTextChange = onManualTextChange,
        onSend = onSendManual,
        onFillSample = onFillSample,
    )
}

@Composable
private fun HidKeyboardSection(
    hidState: HidUiState,
    clipboardPreview: String?,
    manualText: String,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefreshClipboard: () -> Unit,
    onTypeClipboard: () -> Unit,
    onManualTextChange: (String) -> Unit,
    onSendManual: () -> Unit,
    onFillSample: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onRefreshDevices: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onTrimChange: (Boolean) -> Unit,
    onPressEnterChange: (Boolean) -> Unit,
) {
    ConnectionStatusCard(
        state = hidState,
        onConnect = onConnect,
        onDisconnect = onDisconnect,
    )

    ClipboardActionCard(
        title = "Clipboard → Type at Cursor",
        buttonLabel = if (hidState.isTyping) "Typing…" else "Type Clipboard to Mac",
        enabled = hidState.hasBluetoothPermission && hidState.isBluetoothEnabled &&
            !hidState.isTyping &&
            (hidState.connectionState is ConnectionState.Connected || hidState.selectedAddress != null),
        clipboardPreview = clipboardPreview,
        onRefreshClipboard = onRefreshClipboard,
        onAction = onTypeClipboard,
    )

    ManualTypeCard(
        title = "Quick Test / Manual Type",
        buttonLabel = if (hidState.isTyping) "Typing…" else "Type This Text",
        text = manualText,
        enabled = hidState.hasBluetoothPermission && hidState.isBluetoothEnabled && !hidState.isTyping,
        onTextChange = onManualTextChange,
        onSend = onSendManual,
        onFillSample = onFillSample,
    )

    PairedDevicesCard(
        devices = hidState.bondedDevices,
        selectedAddress = hidState.selectedAddress,
        connectedAddress = (hidState.connectionState as? ConnectionState.Connected)?.deviceAddress,
        onSelect = onSelectDevice,
        onRefresh = onRefreshDevices,
        onMakeDiscoverable = onMakeDiscoverable,
        onOpenBluetoothSettings = onOpenBluetoothSettings,
    )

    OptionsCard(
        trimWhitespace = hidState.settings.trimWhitespace,
        pressEnter = hidState.settings.pressEnterAfterTyping,
        onTrimChange = onTrimChange,
        onPressEnterChange = onPressEnterChange,
    )
}

@Composable
private fun ActionNoticeCard(
    title: String,
    body: String,
    buttonLabel: String,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@Composable
private fun ConnectionStatusCard(
    state: HidUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val isConnected = state.connectionState is ConnectionState.Connected
    val isConnecting = state.connectionState is ConnectionState.Connecting

    val containerColor = when {
        isConnected -> MaterialTheme.colorScheme.primaryContainer
        isConnecting -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val badgeLabel = when (val conn = state.connectionState) {
        is ConnectionState.Connected -> "CONNECTED • ${conn.deviceName}"
        is ConnectionState.Connecting -> "CONNECTING • ${conn.deviceName}"
        ConnectionState.Disconnected -> if (state.isRegistered) "HID READY • DISCONNECTED" else "DISCONNECTED"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                },
            ) {
                Text(
                    text = badgeLabel,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isConnected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            Text(
                text = state.lastError ?: state.statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.lastError != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isConnected || isConnecting) {
                    OutlinedButton(onClick = onDisconnect) {
                        Text("Disconnect")
                    }
                } else {
                    Button(
                        onClick = onConnect,
                        enabled = state.hasBluetoothPermission &&
                            state.isBluetoothEnabled &&
                            state.selectedAddress != null,
                    ) {
                        Text("Connect to Selected Mac")
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipboardActionCard(
    title: String,
    buttonLabel: String,
    enabled: Boolean,
    clipboardPreview: String?,
    onRefreshClipboard: () -> Unit,
    onAction: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onRefreshClipboard) {
                    Text("Refresh")
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = clipboardPreview?.takeIf { it.isNotBlank() }
                        ?.let { preview ->
                            val clean = preview.replace("\n", "↵")
                            if (clean.length > 64) clean.take(64) + "…" else clean
                        } ?: "(Clipboard empty or not yet read)",
                    modifier = Modifier.padding(12.dp),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = onAction,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ManualTypeCard(
    title: String,
    buttonLabel: String,
    text: String,
    enabled: Boolean,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onFillSample: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onFillSample) {
                    Text("Fill 123456")
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Enter code or text to send") },
                singleLine = true,
            )

            FilledTonalButton(
                onClick = onSend,
                enabled = enabled && text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@Composable
private fun PairedDevicesCard(
    devices: List<PairedHost>,
    selectedAddress: String?,
    connectedAddress: String?,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Paired Devices",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onRefresh) {
                    Text("Refresh")
                }
            }

            if (devices.isEmpty()) {
                Text(
                    text = "No paired Bluetooth devices found yet. Tap \"Make Discoverable\" below, then pair this phone from your Mac's Bluetooth Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    devices.forEach { host ->
                        val isSelected = host.address == selectedAddress
                        val isConnected = host.address == connectedAddress
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(host.address) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelect(host.address) },
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = host.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                    Text(
                                        text = buildString {
                                            append(host.address)
                                            if (host.isComputer) append(" • Computer")
                                            if (isConnected) append(" • Connected")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onMakeDiscoverable,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Make Discoverable", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenBluetoothSettings,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("BT Settings", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun OptionsCard(
    trimWhitespace: Boolean,
    pressEnter: Boolean,
    onTrimChange: (Boolean) -> Unit,
    onPressEnterChange: (Boolean) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Keyboard Typing Options",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Trim spaces & newlines", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Strips accidental leading/trailing whitespace from copied codes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = trimWhitespace, onCheckedChange = onTrimChange)
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Press Enter after typing", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Automatically submits after typing the code",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = pressEnter, onCheckedChange = onPressEnterChange)
            }
        }
    }
}
