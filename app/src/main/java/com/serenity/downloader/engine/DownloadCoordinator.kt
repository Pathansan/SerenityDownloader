package com.serenity.downloader.engine

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.content.ContextCompat
import com.serenity.downloader.data.DownloadDao
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.data.DownloadStatus
import com.serenity.downloader.data.SerenityPreferences
import com.serenity.downloader.service.DownloadForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class DownloadCoordinator(
    private val context: Context,
    private val dao: DownloadDao,
    private val preferences: SerenityPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val probe = HttpMetadataProbe(okHttpClient)
    private val downloader = MultiThreadDownloader(context, okHttpClient, dao, probe, preferences)

    private data class ActiveTask(
        val job: Job,
        val pauseSignal: AtomicBoolean,
        val cancelSignal: AtomicBoolean
    )

    private val activeTasks = ConcurrentHashMap<Long, ActiveTask>()

    val downloads: Flow<List<DownloadItem>> = dao.observeAllDownloads()

    suspend fun enqueue(
        url: String,
        customFileName: String?,
        threadCount: Int,
        userAgent: String? = null,
        referer: String? = null,
        targetFolderUri: String? = null,
        targetFolderLabel: String? = null
    ): Long {
        val trimmedUrl = url.trim()
        val settings = preferences.settings.value
        val effectiveUa = userAgent?.takeIf { it.isNotBlank() }
            ?: settings.userAgentPreset.value
        val effectiveFolderUri = targetFolderUri ?: settings.defaultSaveFolderUri
        val effectiveFolderLabel = targetFolderLabel ?: settings.defaultSaveFolderLabel

        val resolvedName = if (!customFileName.isNullOrBlank()) {
            customFileName.trim()
        } else {
            runCatching {
                probe.probe(trimmedUrl, effectiveUa, referer).suggestedFileName
            }.getOrElse { "download_${System.currentTimeMillis()}" }
        }

        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        downloadsDir.mkdirs()

        val destinationFile = uniqueFile(downloadsDir, resolvedName)
        val item = DownloadItem(
            url = trimmedUrl,
            fileName = destinationFile.name,
            destinationPath = destinationFile.absolutePath,
            threadCount = threadCount.coerceIn(1, 16),
            targetFolderUri = effectiveFolderUri,
            targetFolderLabel = effectiveFolderLabel,
            userAgent = effectiveUa,
            referer = referer?.takeIf { it.isNotBlank() },
            status = DownloadStatus.QUEUED
        )

        val id = dao.insertDownload(item)
        scheduleNextQueued()
        return id
    }

    fun startDownload(downloadId: Long) {
        scope.launch {
            dao.getDownloadById(downloadId)?.let { item ->
                if (item.status != DownloadStatus.QUEUED && item.status != DownloadStatus.DOWNLOADING) {
                    dao.updateDownload(
                        item.copy(
                            status = DownloadStatus.QUEUED,
                            errorMessage = null,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            scheduleNextQueued()
        }
    }

    fun scheduleNextQueued() {
        scope.launch {
            val settings = preferences.settings.value
            if (!NetworkPolicy.canDownload(context, settings.wifiOnly)) {
                return@launch
            }

            val queued = dao.getDownloadsByStatus(DownloadStatus.QUEUED)
                .sortedBy { it.createdAt }

            for (item in queued) {
                if (activeTasks.size >= settings.maxConcurrentDownloads) break
                if (activeTasks.containsKey(item.id)) continue
                launchTask(item.id)
            }
        }
    }

    private fun launchTask(downloadId: Long) {
        if (activeTasks.containsKey(downloadId)) return

        val pauseSignal = AtomicBoolean(false)
        val cancelSignal = AtomicBoolean(false)
        val job = scope.launch {
            val item = dao.getDownloadById(downloadId) ?: return@launch
            try {
                downloader.execute(item, pauseSignal, cancelSignal)
            } finally {
                activeTasks.remove(downloadId)
                scheduleNextQueued()
            }
        }
        activeTasks[downloadId] = ActiveTask(job, pauseSignal, cancelSignal)
        ensureServiceRunning()
    }

    fun pauseDownload(downloadId: Long) {
        activeTasks[downloadId]?.let { task ->
            task.pauseSignal.set(true)
        } ?: scope.launch {
            dao.getDownloadById(downloadId)?.let { item ->
                if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                    dao.updateDownload(item.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
                }
            }
        }
    }

    fun resumeDownload(downloadId: Long) {
        startDownload(downloadId)
    }

    fun cancelDownload(downloadId: Long) {
        activeTasks[downloadId]?.let { task ->
            task.cancelSignal.set(true)
            task.job.cancel()
        } ?: scope.launch {
            dao.getDownloadById(downloadId)?.let { item ->
                File(item.destinationPath).delete()
                dao.deleteChunksForDownload(downloadId)
                dao.updateDownload(
                    item.copy(
                        downloadedBytes = 0L,
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.CANCELLED
                    )
                )
            }
        }
    }

    fun deleteDownload(downloadId: Long) {
        activeTasks[downloadId]?.let { task ->
            task.cancelSignal.set(true)
            task.job.cancel()
        }
        scope.launch {
            dao.getDownloadById(downloadId)?.let { item ->
                File(item.destinationPath).delete()
            }
            dao.deleteDownload(downloadId)
            scheduleNextQueued()
        }
    }

    fun pauseAll() {
        activeTasks.values.forEach { it.pauseSignal.set(true) }
        scope.launch {
            dao.getDownloadsByStatus(DownloadStatus.QUEUED).forEach { item ->
                dao.updateDownload(item.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
            }
        }
    }

    fun resumeAll() {
        scope.launch {
            dao.getDownloadsByStatus(DownloadStatus.PAUSED).forEach { item ->
                dao.updateDownload(item.copy(status = DownloadStatus.QUEUED, errorMessage = null))
            }
            scheduleNextQueued()
        }
    }

    fun clearCompleted() {
        scope.launch {
            dao.deleteDownloadsByStatus(DownloadStatus.COMPLETED)
        }
    }

    private fun ensureServiceRunning() {
        val intent = Intent(context, DownloadForegroundService::class.java)
        ContextCompat.startForegroundService(context, intent)
    }

    private fun uniqueFile(directory: File, fileName: String): File {
        var candidate = File(directory, fileName)
        if (!candidate.exists()) return candidate

        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var counter = 1
        while (candidate.exists()) {
            val numbered = if (ext.isNotEmpty()) "$base ($counter).$ext" else "$base ($counter)"
            candidate = File(directory, numbered)
            counter++
        }
        return candidate
    }
}
