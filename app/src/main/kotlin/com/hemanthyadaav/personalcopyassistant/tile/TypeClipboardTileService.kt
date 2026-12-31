package com.hemanthyadaav.personalcopyassistant.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.hemanthyadaav.personalcopyassistant.QuickTypeActivity
import com.hemanthyadaav.personalcopyassistant.bt.BtClipboardClient
import com.hemanthyadaav.personalcopyassistant.bt.BtConnectionState

class TypeClipboardTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        BtClipboardClient.init(this)
        updateTileAppearance()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        BtClipboardClient.init(this)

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
        val conn = BtClipboardClient.state.value.connectionState
        tile.state = if (conn is BtConnectionState.Connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (conn) {
                is BtConnectionState.Connected -> "Cmd+V • ${conn.macName}"
                is BtConnectionState.Connecting -> "Connecting…"
                BtConnectionState.Disconnected -> "Mac Cmd+V"
            }
        }
        tile.updateTile()
    }

    private companion object {
        const val TILE_REQUEST_CODE = 2001
    }
}
