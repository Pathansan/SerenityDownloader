package com.serenity.downloader.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.serenity.downloader.MainActivity
import com.serenity.downloader.SerenityApplication
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.data.DownloadStatus
import com.serenity.downloader.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "serenity_downloads"
        const val SUMMARY_NOTIFICATION_ID = 1001
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initialNotification = buildSummaryNotification(emptyList())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                SUMMARY_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(SUMMARY_NOTIFICATION_ID, initialNotification)
        }

        if (observerJob == null) {
            val coordinator = (application as SerenityApplication).coordinator
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            observerJob = serviceScope.launch {
                coordinator.downloads.collectLatest { items ->
                    val active = items.filter {
                        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
                    }
                    if (active.isEmpty()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        notificationManager.notify(
                            SUMMARY_NOTIFICATION_ID,
                            buildSummaryNotification(active)
                        )
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildSummaryNotification(active: List<DownloadItem>): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val primary = active.firstOrNull()
        val title = when {
            active.isEmpty() -> "Preparing downloads..."
            active.size == 1 -> primary!!.fileName
            else -> "Downloading ${active.size} files"
        }

        val totalSpeed = active.sumOf { it.speedBytesPerSec }
        val text = if (primary != null && primary.totalBytes > 0L) {
            val pct = ((primary.downloadedBytes * 100) / primary.totalBytes).toInt().coerceIn(0, 100)
            "$pct% • ${Formatters.formatSpeed(totalSpeed)}"
        } else if (active.isNotEmpty()) {
            "${Formatters.formatBytes(primary?.downloadedBytes ?: 0L)} • ${Formatters.formatSpeed(totalSpeed)}"
        } else {
            "Connecting..."
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)

        if (primary != null && primary.totalBytes > 0L) {
            val progress = ((primary.downloadedBytes * 100) / primary.totalBytes).toInt().coerceIn(0, 100)
            builder.setProgress(100, progress, false)
        } else {
            builder.setProgress(100, 0, true)
        }

        if (primary != null) {
            val downloadDataUri = Uri.parse("serenity://download/${primary.id}")
            val pauseIntent = PendingIntent.getBroadcast(
                this,
                primary.id.hashCode(),
                Intent(this, DownloadActionReceiver::class.java).apply {
                    action = DownloadActionReceiver.ACTION_PAUSE
                    data = downloadDataUri
                    putExtra(DownloadActionReceiver.EXTRA_DOWNLOAD_ID, primary.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cancelIntent = PendingIntent.getBroadcast(
                this,
                primary.id.hashCode(),
                Intent(this, DownloadActionReceiver::class.java).apply {
                    action = DownloadActionReceiver.ACTION_CANCEL
                    data = downloadDataUri
                    putExtra(DownloadActionReceiver.EXTRA_DOWNLOAD_ID, primary.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_media_pause, "Pause", pauseIntent)
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
        }

        return builder.build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows progress and controls for Serenity Downloader"
        }
        manager.createNotificationChannel(channel)
    }
}
