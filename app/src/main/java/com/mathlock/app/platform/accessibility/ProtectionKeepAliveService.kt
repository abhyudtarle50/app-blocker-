package com.mathlock.app.platform.accessibility

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mathlock.app.R

/**
 * Lightweight START_STICKY foreground service started by [MathLockAccessibilityService]
 * to help keep the MathLock process alive under memory pressure or Recents clearing.
 */
class ProtectionKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to start foreground keep-alive notification", e)
        }
        return START_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MathLock protection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps MathLock app protection active in the background."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_inactive)
            .setContentTitle("MathLock active — protecting apps")
            .setContentText("Monitoring selected apps for maths challenges.")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val TAG = "MathLockKeepAlive"
        private const val CHANNEL_ID = "mathlock_protection_channel"
        private const val NOTIFICATION_ID = 4001

        fun start(context: Context) {
            val intent = Intent(context, ProtectionKeepAliveService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { e ->
                Log.e(TAG, "Failed to start ProtectionKeepAliveService", e)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ProtectionKeepAliveService::class.java))
            }
        }
    }
}
