package io.areche.portfwd.service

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
import android.util.Log
import io.areche.portfwd.LocaleHelper
import io.areche.portfwd.MainActivity
import io.areche.portfwd.R

class PortfwdService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var title = ""
    private var text = ""
    private var stopLabel = ""
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        intent.getStringExtra(EXTRA_TITLE)?.let { title = it }
        intent.getStringExtra(EXTRA_TEXT)?.let { text = it }
        intent.getStringExtra(EXTRA_STOP_LABEL)?.let { stopLabel = it }
        if (title.isBlank()) title = localeString(R.string.session_notification_title)
        if (text.isBlank()) text = localeString(R.string.session_notification_connecting)
        if (stopLabel.isBlank()) stopLabel = localeString(R.string.session_notification_stop)

        createChannel()
        val notification = buildNotification()
        if (!foregroundStarted) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        SERVICE_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(SERVICE_ID, notification)
                }
                foregroundStarted = true
                Log.i(TAG, "foreground session started type=dataSync")
            } catch (error: Exception) {
                Log.e(TAG, "could not enter the foreground", error)
                stopSelf()
                return START_NOT_STICKY
            }
        } else {
            notificationManager()?.notify(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.i(TAG, "task removed, stopping forwarding and the process")
        stopSelf()
        super.onTaskRemoved(rootIntent)
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onDestroy() {
        Log.i(TAG, "foreground session stopped")
        if (foregroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            foregroundStarted = false
        }
        releaseWakeLock()
        instance = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notificationManager(): NotificationManager? =
        getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun localeString(id: Int, vararg args: Any): String =
        LocaleHelper.getString(applicationContext, id, *args)

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = notificationManager() ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            localeString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        channel.description = localeString(R.string.notification_channel_description)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val launch = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, StopReceiver::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getBroadcast(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder.setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(pending)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                stopLabel,
                stopPending,
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun acquireWakeLock() {
        try {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RNSPortfwd::Session")
            wakeLock?.setReferenceCounted(false)
            wakeLock?.acquire()
        } catch (error: Exception) {
            Log.w(TAG, "could not acquire the session wake lock", error)
            wakeLock = null
        }
    }

    private fun releaseWakeLock() {
        try {
            val lock = wakeLock
            if (lock != null && lock.isHeld) lock.release()
        } catch (error: Exception) {
            Log.w(TAG, "could not release the session wake lock", error)
        }
        wakeLock = null
    }

    companion object {
        private const val TAG = "PORTFWD_BACKGROUND"
        private const val CHANNEL_ID = "portfwd_session"
        private const val NOTIFICATION_ID = 48
        private const val SERVICE_ID = 48
        private const val ACTION_START = "io.areche.portfwd.action.START"
        private const val ACTION_STOP = "io.areche.portfwd.action.STOP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_STOP_LABEL = "stop_label"

        @Volatile
        private var instance: PortfwdService? = null

        fun start(context: Context, title: String, text: String, stopLabel: String): Boolean {
            val intent = Intent(context, PortfwdService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
                putExtra(EXTRA_STOP_LABEL, stopLabel)
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (error: Exception) {
                Log.e(TAG, "could not start foreground session", error)
                false
            }
        }

        fun update(context: Context, title: String, text: String, stopLabel: String): Boolean {
            val service = instance ?: return false
            service.title = title
            service.text = text
            service.stopLabel = stopLabel
            return try {
                service.createChannel()
                service.notificationManager()?.notify(NOTIFICATION_ID, service.buildNotification())
                true
            } catch (error: Exception) {
                Log.e(TAG, "could not update notification", error)
                false
            }
        }

        fun isRunning(): Boolean = instance != null

        fun stop(context: Context) {
            context.stopService(Intent(context, PortfwdService::class.java))
        }
    }
}
