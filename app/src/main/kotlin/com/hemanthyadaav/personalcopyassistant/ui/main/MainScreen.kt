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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hemanthyadaav.personalcopyassistant.BuildConfig
import com.hemanthyadaav.personalcopyassistant.bt.BtConnectionState
import com.hemanthyadaav.personalcopyassistant.bt.BtUiState
import com.hemanthyadaav.personalcopyassistant.bt.PairedMac

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainScreenViewModel,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onReadClipboard: () -> String?,
) {
    val btState by viewModel.btState.collectAsStateWithLifecycle()
    val isAutoSyncRunning by viewModel.isAutoSyncServiceRunning.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(extras.feedbackMessage) {
        val msg = extras.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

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
                            text = "Bluetooth Mac Clipboard Sync (Cmd+V)",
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!btState.hasConnectPermission) {
                ActionNoticeCard(
                    title = "Bluetooth Permission Needed",
                    body = "Allow Nearby Devices so this phone can send copied text to your paired Mac.",
                    buttonLabel = "Grant Permission",
                    onClick = onRequestPermissions,
                )
            } else if (!btState.isBluetoothEnabled) {
                ActionNoticeCard(
                    title = "Bluetooth Is Off",
                    body = "Turn on Bluetooth to sync clipboard copies to your Mac.",
                    buttonLabel = "Turn On Bluetooth",
                    onClick = onEnableBluetooth,
                )
            }

            // 1. Live Bluetooth Connection Status Card
            ConnectionStatusCard(
                btState = btState,
                onConnect = viewModel::connectMac,
                onDisconnect = viewModel::disconnectMac,
            )

            // 2. Auto-Sync Every Copy (autosync flavor) or 1-Tap Shortcut Tip (standard flavor)
            if (BuildConfig.AUTO_SYNC_SUPPORTED) {
                AutoSyncCard(
                    autoSyncEnabled = extras.settings.autoSyncOnCopy,
                    isServiceRunning = isAutoSyncRunning,
                    onToggle = viewModel::setAutoSyncOnCopy,
                    onOpenAppInfoSettings = onOpenAppInfoSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                )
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
                            text = "Add the \"Send to Mac\" Quick Settings tile (next to Wi-Fi & Bluetooth) or use Share → Send to Mac to sync your clipboard without switching apps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 3. Primary Clipboard Action Card
            ClipboardSendCard(
                btState = btState,
                clipboardPreview = extras.clipboardPreview,
                onRefreshClipboard = { viewModel.updateClipboardPreview(onReadClipboard()) },
                onSendClipboard = {
                    val current = onReadClipboard()
                    viewModel.updateClipboardPreview(current)
                    viewModel.sendToMacClipboard(current.orEmpty())
                },
            )

            // 4. Quick Test Input Card
            QuickTestCard(
                text = extras.manualText,
                isSending = btState.isSending,
                enabled = btState.hasConnectPermission && btState.isBluetoothEnabled,
                onTextChange = viewModel::updateManualText,
                onSend = { viewModel.sendToMacClipboard(extras.manualText) },
                onFillSample = { viewModel.updateManualText("123456") },
            )

            // 5. Paired Mac Picker Card
            PairedMacsCard(
                devices = btState.bondedDevices,
                selectedAddress = btState.selectedAddress,
                connectedAddress = (btState.connectionState as? BtConnectionState.Connected)?.macAddress,
                onSelect = viewModel::selectDevice,
                onRefresh = viewModel::refreshBluetoothState,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ActionNoticeCard(
    title: String,
    body: String,
    buttonLabel: String,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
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
    btState: BtUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val isConnected = btState.connectionState is BtConnectionState.Connected
    val isConnecting = btState.connectionState is BtConnectionState.Connecting

    val containerColor = when {
        isConnected -> MaterialTheme.colorScheme.primaryContainer
        isConnecting -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val badgeLabel = when (val conn = btState.connectionState) {
        is BtConnectionState.Connected -> "CONNECTED • ${conn.macName}"
        is BtConnectionState.Connecting -> "CONNECTING • ${conn.macName}"
        BtConnectionState.Disconnected -> "DISCONNECTED"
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
                text = btState.lastError ?: btState.statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = if (btState.lastError != null) {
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
                        enabled = !isConnecting && btState.hasConnectPermission &&
                            btState.isBluetoothEnabled && btState.selectedAddress != null,
                    ) {
                        Text(if (isConnecting) "Connecting…" else "Connect to Mac")
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoSyncCard(
    autoSyncEnabled: Boolean,
    isServiceRunning: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-Sync Every Copy",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (isServiceRunning) {
                            "Active — every copy automatically lands on Mac Cmd+V!"
                        } else {
                            "Enable Accessibility Service once so every copy syncs automatically."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = autoSyncEnabled, onCheckedChange = onToggle)
            }

            if (!isServiceRunning) {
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
}

@Composable
private fun ClipboardSendCard(
    btState: BtUiState,
    clipboardPreview: String?,
    onRefreshClipboard: () -> Unit,
    onSendClipboard: () -> Unit,
) {
    val enabled = btState.hasConnectPermission && btState.isBluetoothEnabled &&
        !btState.isSending && btState.selectedAddress != null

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
                    text = "Clipboard → Mac Cmd+V",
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
                onClick = onSendClipboard,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Text(
                    text = if (btState.isSending) "Sending…" else "Send Clipboard to Mac (Cmd+V)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun QuickTestCard(
    text: String,
    isSending: Boolean,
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
                    text = "Quick Test → Mac Cmd+V",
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
                placeholder = { Text("Enter code or text to copy to Mac") },
                singleLine = true,
            )

            FilledTonalButton(
                onClick = onSend,
                enabled = enabled && !isSending && text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isSending) "Sending…" else "Copy This to Mac (Cmd+V)")
            }
        }
    }
}

@Composable
private fun PairedMacsCard(
    devices: List<PairedMac>,
    selectedAddress: String?,
    connectedAddress: String?,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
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
                    text = "Paired Mac",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onRefresh) {
                    Text("Refresh")
                }
            }

            if (devices.isEmpty()) {
                Text(
                    text = "No paired Bluetooth devices found. Pair your phone with your Mac in Bluetooth Settings first.",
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

            OutlinedButton(
                onClick = onOpenBluetoothSettings,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open Bluetooth Settings")
            }
        }
    }
}
