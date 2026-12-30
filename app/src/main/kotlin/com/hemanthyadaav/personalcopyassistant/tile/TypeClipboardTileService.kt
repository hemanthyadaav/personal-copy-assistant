package com.hemanthyadaav.personalcopyassistant.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.hemanthyadaav.personalcopyassistant.QuickTypeActivity
import com.hemanthyadaav.personalcopyassistant.ble.BleClipboardClient
import com.hemanthyadaav.personalcopyassistant.ble.BleConnectionState
import com.hemanthyadaav.personalcopyassistant.data.AppPreferences
import com.hemanthyadaav.personalcopyassistant.data.SendMode
import com.hemanthyadaav.personalcopyassistant.hid.ConnectionState
import com.hemanthyadaav.personalcopyassistant.hid.HidKeyboardController

class TypeClipboardTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        HidKeyboardController.init(this)
        BleClipboardClient.init(this)
        updateTileAppearance()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        HidKeyboardController.init(this)
        BleClipboardClient.init(this)

        val intent = Intent(this, QuickTypeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                TILE_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTileAppearance() {
        val tile = qsTile ?: return
        val settings = AppPreferences(this).load()
        when (settings.sendMode) {
            SendMode.BLE_CLIPBOARD -> {
                val bleConn = BleClipboardClient.state.value.connectionState
                tile.state = if (bleConn is BleConnectionState.Connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = when (bleConn) {
                        is BleConnectionState.Connected -> "Cmd+V • ${bleConn.macName}"
                        BleConnectionState.Scanning -> "Scanning…"
                        is BleConnectionState.Connecting -> "Connecting…"
                        BleConnectionState.Disconnected -> "Mac Cmd+V"
                    }
                }
            }
            SendMode.HID_KEYBOARD -> {
                val state = HidKeyboardController.state.value
                when (val conn = state.connectionState) {
                    is ConnectionState.Connected -> {
                        tile.state = Tile.STATE_ACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            tile.subtitle = "Type • ${conn.deviceName}"
                        }
                    }
                    is ConnectionState.Connecting -> {
                        tile.state = Tile.STATE_ACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            tile.subtitle = "Connecting…"
                        }
                    }
                    ConnectionState.Disconnected -> {
                        tile.state = Tile.STATE_INACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            tile.subtitle = state.settings.lastDeviceName ?: "BT Keyboard"
                        }
                    }
                }
            }
        }
        tile.updateTile()
    }

    private companion object {
        const val TILE_REQUEST_CODE = 2001
    }
}
