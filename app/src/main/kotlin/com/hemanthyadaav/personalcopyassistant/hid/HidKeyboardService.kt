package com.hemanthyadaav.personalcopyassistant.hid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.hemanthyadaav.personalcopyassistant.MainActivity
import com.hemanthyadaav.personalcopyassistant.QuickTypeActivity
import com.hemanthyadaav.personalcopyassistant.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class HidKeyboardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        HidKeyboardController.init(this)
        ensureNotificationChannel()

        serviceScope.launch {
            HidKeyboardController.state.collectLatest { uiState ->
                updateNotification(uiState)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            HidKeyboardController.shutdown()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!HidKeyboardController.hasBluetoothConnectPermission(this)) {
            Log.w(TAG, "Cannot start connectedDevice FGS without BLUETOOTH_CONNECT permission")
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification(HidKeyboardController.state.value)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    } else {
                        0
                    },
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to start foreground service", e)
            stopSelf()
            return START_NOT_STICKY
        }

        HidKeyboardController.bindHidProfile()
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Bluetooth Keyboard Connection",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps your phone connected to your Mac for instant 1-tap OTP typing."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(state: HidUiState) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun buildNotification(state: HidUiState): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val quickTypeIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, QuickTypeActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, HidKeyboardService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = when (val conn = state.connectionState) {
            is ConnectionState.Connected -> "Connected to ${conn.deviceName}"
            is ConnectionState.Connecting -> "Connecting to ${conn.deviceName}…"
            ConnectionState.Disconnected -> "Personal Copy Assistant ready"
        }

        val subtitle = when (state.connectionState) {
            is ConnectionState.Connected -> "Tap \"Type Clipboard\" to send your copied code."
            is ConnectionState.Connecting -> "Establishing Bluetooth keyboard link…"
            ConnectionState.Disconnected -> "Tap to connect to your Mac."
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_keyboard)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .addAction(R.drawable.ic_tile_keyboard, "Type Clipboard", quickTypeIntent)
            .addAction(0, "Disconnect", disconnectIntent)
            .build()
    }

    companion object {
        private const val TAG = "HidKeyboardService"
        private const val CHANNEL_ID = "hid_keyboard_connection"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.hemanthyadaav.personalcopyassistant.action.STOP"

        fun start(context: Context) {
            if (!HidKeyboardController.hasBluetoothConnectPermission(context)) return
            val intent = Intent(context, HidKeyboardService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { Log.e(TAG, "Unable to start HidKeyboardService", it) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, HidKeyboardService::class.java).setAction(ACTION_STOP)
            runCatching {
                context.startService(intent)
            }.onFailure { Log.w(TAG, "Unable to stop HidKeyboardService", it) }
        }
    }
}
