package com.example.system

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import java.lang.ref.WeakReference

/**
 * Foreground dataSync service keeping the Janiverse OS Node A HTTP server alive
 * when the user switches to other apps, with a live notification and Stop action.
 */
class NodeAServerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serverRef?.get()?.stop()
                onStoppedCallback?.invoke()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val port = intent?.getIntExtra(EXTRA_PORT, serverRef?.get()?.state?.value?.port ?: 8765) ?: 8765
                val notification = buildNotification(port)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                }
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Janiverse Node A Server",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps the self-hosted Node A HTTP gateway running in the background."
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(port: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, NodeAServerService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("JANIVERSE OS • ONLINE")
            .setContentText("Node A HTTP Gateway listening on 0.0.0.0:$port")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Server", stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "janiverse_node_a_server"
        const val NOTIFICATION_ID = 4701
        const val ACTION_START = "com.example.action.START_NODE_A_SERVER"
        const val ACTION_STOP = "com.example.action.STOP_NODE_A_SERVER"
        const val EXTRA_PORT = "extra_port"

        @Volatile
        private var serverRef: WeakReference<NodeALocalServer>? = null

        @Volatile
        private var onStoppedCallback: (() -> Unit)? = null

        @Volatile
        var isServiceRequested: Boolean = false
            private set

        fun attachServer(server: NodeALocalServer, onStopped: (() -> Unit)? = null) {
            serverRef = WeakReference(server)
            onStoppedCallback = onStopped
        }

        fun startService(context: Context, port: Int) {
            isServiceRequested = true
            runCatching {
                val intent = Intent(context, NodeAServerService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_PORT, port)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopService(context: Context) {
            isServiceRequested = false
            runCatching {
                val intent = Intent(context, NodeAServerService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }
}
