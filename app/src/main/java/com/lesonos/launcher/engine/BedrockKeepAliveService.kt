package com.lesonos.launcher.engine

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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lesonos.launcher.R
import com.lesonos.launcher.data.store.LauncherLogger

/**
 * Foreground service (analogous to LeviLauncher v1.7.2 foreground service) that keeps
 * the launcher process & partial wake lock active while Minecraft Bedrock is running,
 * reducing Android Doze / background network suspension that causes server disconnects.
 */
class BedrockKeepAliveService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            LauncherLogger.info("KeepAlive", "Фоновый сервис удержания сессии остановлен.")
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val serverLabel = intent?.getStringExtra(EXTRA_SERVER_LABEL).orEmpty().ifBlank { "LesonOS-MC" }
        ensureChannel()
        val notification = buildNotification(serverLabel)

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
            acquireWakeLock()
            LauncherLogger.info("KeepAlive", "Foreground Service активен для $serverLabel (защита от вылета в фоне).")
        }.onFailure { err ->
            LauncherLogger.warn("KeepAlive", "Не удалось запустить Foreground Service: ${err.message}")
            stopSelf()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LesonOS:BedrockKeepAlive").apply {
            setReferenceCounted(false)
            // 4 hours safety timeout
            acquire(4 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Сессия Minecraft Bedrock",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Удерживает сеть и процесс при сворачивании Minecraft Bedrock"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(serverLabel: String): Notification {
        val returnIntent = packageManager.getLaunchIntentForPackage(BedrockManager.PKG_BEDROCK)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val returnPending = returnIntent?.let {
            PendingIntent.getActivity(
                this,
                1,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val stopIntent = Intent(this, BedrockKeepAliveService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("LesonOS • Сессия Bedrock активна")
            .setContentText("Сервер: $serverLabel • Защита от разрыва соединения в фоне")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Остановить", stopPending)

        if (returnPending != null) {
            builder.setContentIntent(returnPending)
            builder.addAction(0, "В Minecraft", returnPending)
        }

        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "lesonos_bedrock_keepalive"
        private const val NOTIFICATION_ID = 19132
        private const val ACTION_STOP = "com.lesonos.launcher.action.STOP_KEEPALIVE"
        private const val EXTRA_SERVER_LABEL = "extra_server_label"

        fun start(context: Context, serverLabel: String) {
            val intent = Intent(context, BedrockKeepAliveService::class.java).apply {
                putExtra(EXTRA_SERVER_LABEL, serverLabel)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, BedrockKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
