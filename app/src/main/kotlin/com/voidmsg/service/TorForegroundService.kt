package com.voidmsg.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.voidmsg.core.tor.TorManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground service keeping the app (and thus the bound Tor process) alive
 * (architecture 09, 10 Risk 1). It shares the singleton [TorManager] (Hilt), which
 * runs the real tor via TorService and publishes the hidden service. START_STICKY
 * asks the OS to restart after a low-memory kill. Notification is minimal (07 §7.4).
 */
@AndroidEntryPoint
class TorForegroundService : Service() {

    @Inject
    lateinit var torManager: TorManager

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        torManager.start()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "VOID network", NotificationManager.IMPORTANCE_MIN)
            .apply { setShowBadge(false) }
        manager.createNotificationChannel(channel)
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("VOID")
            .setContentText("running")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "void_tor"
        private const val NOTIFICATION_ID = 1
    }
}
