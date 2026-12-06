package com.serenity.downloader.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.serenity.downloader.MainActivity
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.util.DownloadFileHelper
import com.serenity.downloader.util.Formatters

object DownloadNotificationHelper {
    private const val EVENTS_CHANNEL_ID = "serenity_download_events"

    fun showCompleted(context: Context, item: DownloadItem) {
        if (!hasNotificationPermission(context)) return
        ensureEventsChannel(context)

        val openIntent = DownloadFileHelper.buildOpenFileIntent(context, item)
            ?: Intent(context, MainActivity::class.java)
        val pendingOpen = PendingIntent.getActivity(
            context,
            (item.id.toInt() + 20000),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sizeLabel = if (item.totalBytes > 0L) Formatters.formatBytes(item.totalBytes) else "Saved"
        val notification = NotificationCompat.Builder(context, EVENTS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(item.fileName)
            .setContentText("Download complete ($sizeLabel) • Tap to open")
            .setContentIntent(pendingOpen)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(20000 + item.id.toInt(), notification)
    }

    fun showFailed(context: Context, item: DownloadItem) {
        if (!hasNotificationPermission(context)) return
        ensureEventsChannel(context)

        val appIntent = PendingIntent.getActivity(
            context,
            (item.id.toInt() + 30000),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val retryIntent = PendingIntent.getBroadcast(
            context,
            item.id.hashCode(),
            Intent(context, DownloadActionReceiver::class.java).apply {
                action = DownloadActionReceiver.ACTION_RESUME
                data = Uri.parse("serenity://download/${item.id}")
                putExtra(DownloadActionReceiver.EXTRA_DOWNLOAD_ID, item.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, EVENTS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Failed: ${item.fileName}")
            .setContentText(item.errorMessage ?: "Download interrupted")
            .setContentIntent(appIntent)
            .addAction(android.R.drawable.ic_menu_rotate, "Retry", retryIntent)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(30000 + item.id.toInt(), notification)
    }

    private fun ensureEventsChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            EVENTS_CHANNEL_ID,
            "Completed & Failed Downloads",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifies when a download finishes or fails"
        }
        manager.createNotificationChannel(channel)
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }
}
