package com.serenity.downloader.engine

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val torrentDownloader = TorrentDownloader(context, okHttpClient, dao, preferences)

    private data class ActiveTask(
        val job: Job,
        val pauseSignal: AtomicBoolean,
        val cancelSignal: AtomicBoolean
    )

    private val activeTasks = ConcurrentHashMap<Long, ActiveTask>()
    private val scheduledJobs = ConcurrentHashMap<Long, Job>()
    private val scheduleMutex = Mutex()

    val downloads: Flow<List<DownloadItem>> = dao.observeAllDownloads()

    init {
        registerWifiCallback()
        restorePendingTimers()
    }

    private fun registerWifiCallback() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()

        runCatching {
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        scheduleNextQueued()
                    }
                }
            )
        }
    }

    private fun restorePendingTimers() {
        scope.launch {
            val now = System.currentTimeMillis()
            // Recover any downloads left in DOWNLOADING after an unexpected process death
            dao.getDownloadsByStatus(DownloadStatus.DOWNLOADING).forEach { item ->
                if (!activeTasks.containsKey(item.id)) {
                    dao.updateDownload(
                        item.copy(
                            status = DownloadStatus.PAUSED,
                            speedBytesPerSec = 0L,
                            updatedAt = now
                        )
                    )
                }
            }
            dao.getDownloadsByStatus(DownloadStatus.QUEUED).forEach { item ->
                val target = item.scheduledAt
                if (target != null && target > now) {
                    scheduleTimer(item.id, target - now)
                }
            }
            scheduleNextQueued()
        }
    }

    suspend fun probeUrl(
        url: String,
        userAgent: String? = null,
        referer: String? = null,
        cookies: String? = null
    ): Result<RemoteFileMetadata> {
        val effectiveUa = userAgent?.takeIf { it.isNotBlank() }
            ?: preferences.settings.value.userAgentPreset.value
        return runCatching {
            probe.probe(url.trim(), effectiveUa, referer, cookies)
        }
    }

    suspend fun enqueue(
        url: String,
        customFileName: String?,
        threadCount: Int,
        userAgent: String? = null,
        referer: String? = null,
        cookies: String? = null,
        targetFolderUri: String? = null,
        targetFolderLabel: String? = null,
        scheduledAt: Long? = null
    ): Long {
        val trimmedUrl = url.trim()
        val settings = preferences.settings.value
        val effectiveUa = userAgent?.takeIf { it.isNotBlank() }
            ?: settings.userAgentPreset.value
        val effectiveFolderUri = targetFolderUri ?: settings.defaultSaveFolderUri
        val effectiveFolderLabel = targetFolderLabel ?: settings.defaultSaveFolderLabel

        val isTorrentSource = isTorrentUri(trimmedUrl)
        val rawName = when {
            !customFileName.isNullOrBlank() -> customFileName.trim()
            trimmedUrl.startsWith("magnet:", ignoreCase = true) -> {
                extractMagnetDisplayName(trimmedUrl) ?: "magnet_${System.currentTimeMillis()}"
            }
            isTorrentSource -> "torrent_${System.currentTimeMillis()}"
            else -> {
                runCatching {
                    probe.probe(trimmedUrl, effectiveUa, referer, cookies).suggestedFileName
                }.getOrElse { "download_${System.currentTimeMillis()}" }
            }
        }
        val resolvedName = sanitizeFileName(rawName)

        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        downloadsDir.mkdirs()

        val destinationFile = uniqueFile(downloadsDir, resolvedName)
        val item = DownloadItem(
            url = trimmedUrl,
            fileName = destinationFile.name,
            destinationPath = destinationFile.absolutePath,
            threadCount = threadCount.coerceIn(1, 16),
            isTorrent = isTorrentSource,
            targetFolderUri = effectiveFolderUri,
            targetFolderLabel = effectiveFolderLabel,
            userAgent = effectiveUa,
            referer = referer?.takeIf { it.isNotBlank() },
            cookies = cookies?.takeIf { it.isNotBlank() },
            scheduledAt = scheduledAt,
            status = DownloadStatus.QUEUED
        )

        val id = dao.insertDownload(item)
        val now = System.currentTimeMillis()
        if (scheduledAt != null && scheduledAt > now) {
            scheduleTimer(id, scheduledAt - now)
        } else {
            scheduleNextQueued()
        }
        return id
    }

    private fun scheduleTimer(downloadId: Long, delayMs: Long) {
        scheduledJobs[downloadId]?.cancel()
        scheduledJobs[downloadId] = scope.launch {
            delay(delayMs)
            scheduledJobs.remove(downloadId)
            dao.getDownloadById(downloadId)?.let { item ->
                if (item.status == DownloadStatus.QUEUED) {
                    dao.updateDownload(item.copy(scheduledAt = null, updatedAt = System.currentTimeMillis()))
                    scheduleNextQueued()
                }
            }
        }
    }

    fun startDownload(downloadId: Long) {
        scheduledJobs.remove(downloadId)?.cancel()
        scope.launch {
            dao.getDownloadById(downloadId)?.let { item ->
                if (item.status != DownloadStatus.DOWNLOADING) {
                    dao.updateDownload(
                        item.copy(
                            status = DownloadStatus.QUEUED,
                            scheduledAt = null,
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
            scheduleMutex.withLock {
                val settings = preferences.settings.value
                if (!NetworkPolicy.canDownload(context, settings.wifiOnly)) {
                    return@withLock
                }

                val now = System.currentTimeMillis()
                val queued = dao.getDownloadsByStatus(DownloadStatus.QUEUED)
                    .filter { it.scheduledAt == null || it.scheduledAt <= now }
                    .sortedBy { it.createdAt }

                for (item in queued) {
                    if (activeTasks.size >= settings.maxConcurrentDownloads) break
                    if (activeTasks.containsKey(item.id)) continue
                    launchTask(item.id)
                }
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
                if (item.isTorrent || isTorrentUri(item.url)) {
                    torrentDownloader.execute(item, pauseSignal, cancelSignal)
                } else {
                    downloader.execute(item, pauseSignal, cancelSignal)
                }
            } finally {
                activeTasks.remove(downloadId)
                scheduleNextQueued()
            }
        }
        activeTasks[downloadId] = ActiveTask(job, pauseSignal, cancelSignal)
        ensureServiceRunning()
    }

    fun pauseDownload(downloadId: Long) {
        scheduledJobs.remove(downloadId)?.cancel()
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
        scheduledJobs.remove(downloadId)?.cancel()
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
        scheduledJobs.remove(downloadId)?.cancel()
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
        scheduledJobs.values.forEach { it.cancel() }
        scheduledJobs.clear()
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
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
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

    private fun isTorrentUri(uri: String): Boolean {
        val lower = uri.lowercase()
        if (lower.startsWith("magnet:") || lower.substringBefore('?').endsWith(".torrent")) {
            return true
        }
        if (lower.startsWith("content://")) {
            val parsed = runCatching { android.net.Uri.parse(uri) }.getOrNull() ?: return false
            val mimeType = runCatching { context.contentResolver.getType(parsed) }.getOrNull()
            return mimeType.equals("application/x-bittorrent", ignoreCase = true) ||
                parsed.lastPathSegment?.endsWith(".torrent", ignoreCase = true) == true
        }
        return false
    }

    private fun sanitizeFileName(raw: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = leaf.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            "download_${System.currentTimeMillis()}"
        } else {
            cleaned
        }
    }

    private fun extractMagnetDisplayName(magnetUri: String): String? {
        val query = magnetUri.substringAfter('?', "")
        if (query.isBlank()) return null
        val dnParam = query.split('&')
            .firstOrNull { it.startsWith("dn=", ignoreCase = true) }
            ?.substringAfter('=')
            ?: return null
        val decoded = runCatching {
            java.net.URLDecoder.decode(dnParam, "UTF-8")
        }.getOrElse { android.net.Uri.decode(dnParam) }
        return decoded.takeIf { it.isNotBlank() }
    }
}
