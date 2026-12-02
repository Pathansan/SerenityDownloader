package com.serenity.downloader.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.serenity.downloader.SerenityApplication

class DownloadActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_PAUSE = "com.serenity.downloader.ACTION_PAUSE"
        const val ACTION_RESUME = "com.serenity.downloader.ACTION_RESUME"
        const val ACTION_CANCEL = "com.serenity.downloader.ACTION_CANCEL"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val downloadId = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
        if (downloadId == -1L) return

        val coordinator = (context.applicationContext as SerenityApplication).coordinator
        when (intent.action) {
            ACTION_PAUSE -> coordinator.pauseDownload(downloadId)
            ACTION_RESUME -> coordinator.resumeDownload(downloadId)
            ACTION_CANCEL -> coordinator.cancelDownload(downloadId)
        }
    }
}
