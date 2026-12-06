package com.serenity.downloader.engine

import android.content.Context
import android.net.Uri
import android.util.Log
import com.serenity.downloader.data.DownloadDao
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.data.DownloadStatus
import com.serenity.downloader.data.SerenityPreferences
import com.serenity.downloader.service.DownloadNotificationHelper
import com.serenity.downloader.util.DownloadFileHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class TorrentDownloader(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val dao: DownloadDao,
    private val preferences: SerenityPreferences
) {
    private val sessionManager = SessionManager()
    private val sessionLock = Any()

    private fun ensureSessionStarted() {
        synchronized(sessionLock) {
            if (!sessionManager.isRunning) {
                sessionManager.start()
            }
        }
    }

    suspend fun execute(
        item: DownloadItem,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean
    ) = withContext(Dispatchers.IO) {
        var currentItem = item
        var handle: TorrentHandle? = null
        val saveDir = File(currentItem.destinationPath).let { file ->
            if (file.extension.equals("torrent", ignoreCase = true) || !file.isDirectory) {
                File(file.parentFile, "torrent_${currentItem.id}")
            } else {
                file
            }
        }
        saveDir.mkdirs()

        try {
            ensureSessionStarted()

            currentItem = currentItem.copy(
                status = DownloadStatus.DOWNLOADING,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
            dao.updateDownload(currentItem)

            val torrentInfo = resolveTorrentInfo(currentItem.url, saveDir)
                ?: throw IOException(
                    if (currentItem.url.startsWith("magnet:", ignoreCase = true)) {
                        "Timed out fetching magnet metadata (no peers or trackers reachable)"
                    } else {
                        "Unable to load torrent metadata"
                    }
                )

            val resolvedName = torrentInfo.name().ifBlank { currentItem.fileName }
            val totalSize = torrentInfo.totalSize()
            currentItem = currentItem.copy(
                fileName = resolvedName,
                totalBytes = totalSize,
                destinationPath = if (torrentInfo.numFiles() == 1) {
                    File(saveDir, torrentInfo.files().filePath(0)).absolutePath
                } else {
                    saveDir.absolutePath
                },
                updatedAt = System.currentTimeMillis()
            )
            dao.updateDownload(currentItem)

            sessionManager.download(torrentInfo, saveDir)
            handle = sessionManager.find(torrentInfo.infoHash())
                ?: throw IOException("Failed to attach torrent handle")

            handle.resume()

            while (!pauseSignal.get() && !cancelSignal.get()) {
                val st = handle.status()
                val done = st.totalWantedDone()
                val total = st.totalWanted().takeIf { it > 0L } ?: totalSize
                val speed = st.downloadPayloadRate().toLong().coerceAtLeast(0L)
                val seeds = st.numSeeds()
                val peers = st.numPeers()

                currentItem = currentItem.copy(
                    totalBytes = total,
                    downloadedBytes = done,
                    speedBytesPerSec = speed,
                    seeds = seeds,
                    peers = peers,
                    status = DownloadStatus.DOWNLOADING,
                    updatedAt = System.currentTimeMillis()
                )
                dao.updateDownload(currentItem)

                if (st.isFinished || st.isSeeding) {
                    break
                }
                delay(1_000L)
            }

            when {
                cancelSignal.get() -> {
                    runCatching { sessionManager.remove(handle) }
                    saveDir.deleteRecursively()
                    dao.updateDownload(
                        currentItem.copy(
                            downloadedBytes = 0L,
                            speedBytesPerSec = 0L,
                            status = DownloadStatus.CANCELLED,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                pauseSignal.get() -> {
                    runCatching { handle.pause() }
                    dao.updateDownload(
                        currentItem.copy(
                            speedBytesPerSec = 0L,
                            status = DownloadStatus.PAUSED,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                else -> {
                    runCatching { handle.pause() }
                    val settings = preferences.settings.value
                    var publicUri: String? = null
                    if (torrentInfo.numFiles() == 1) {
                        val singleFile = File(saveDir, torrentInfo.files().filePath(0))
                        if (singleFile.exists() && (!currentItem.targetFolderUri.isNullOrBlank() || settings.autoExportToDownloads)) {
                            publicUri = DownloadFileHelper.exportCompletedFile(
                                context = context,
                                sourcePath = singleFile.absolutePath,
                                fileName = singleFile.name,
                                targetFolderUri = currentItem.targetFolderUri ?: settings.defaultSaveFolderUri,
                                categorizeSubfolders = settings.categorizeSubfolders
                            )
                        }
                    }

                    val completedItem = currentItem.copy(
                        downloadedBytes = currentItem.totalBytes,
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.COMPLETED,
                        publicUri = publicUri,
                        updatedAt = System.currentTimeMillis()
                    )
                    dao.updateDownload(completedItem)
                    DownloadNotificationHelper.showCompleted(context, completedItem)
                }
            }
        } catch (ce: CancellationException) {
            handle?.let { runCatching { it.pause() } }
            if (cancelSignal.get()) {
                handle?.let { runCatching { sessionManager.remove(it) } }
                saveDir.deleteRecursively()
                dao.updateDownload(
                    currentItem.copy(
                        downloadedBytes = 0L,
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.CANCELLED,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            } else if (pauseSignal.get()) {
                dao.updateDownload(
                    currentItem.copy(
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.PAUSED,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            throw ce
        } catch (e: Exception) {
            Log.e("TorrentDownloader", "Torrent download failed for ${currentItem.url}", e)
            val failedItem = currentItem.copy(
                speedBytesPerSec = 0L,
                status = DownloadStatus.FAILED,
                errorMessage = e.localizedMessage ?: "Torrent download failed",
                updatedAt = System.currentTimeMillis()
            )
            dao.updateDownload(failedItem)
            DownloadNotificationHelper.showFailed(context, failedItem)
        }
    }

    private fun resolveTorrentInfo(source: String, tempDir: File): TorrentInfo? {
        val tempTorrent = File(tempDir, ".metadata.torrent")
        if (tempTorrent.exists() && tempTorrent.length() > 0L) {
            return runCatching { TorrentInfo(tempTorrent) }.getOrNull()
        }

        val bytes: ByteArray? = when {
            source.startsWith("magnet:", ignoreCase = true) -> {
                Log.d("TorrentDownloader", "Fetching magnet metadata (120s timeout)...")
                sessionManager.fetchMagnet(source, 120, tempDir)
            }
            source.startsWith("content://", ignoreCase = true) -> {
                context.contentResolver.openInputStream(Uri.parse(source))?.use { it.readBytes() }
            }
            source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true) -> {
                val req = Request.Builder().url(source).build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    resp.body?.bytes()
                }
            }
            else -> {
                val local = File(source)
                if (local.exists()) local.readBytes() else null
            }
        }

        if (bytes == null || bytes.isEmpty()) return null
        tempTorrent.writeBytes(bytes)
        return TorrentInfo(tempTorrent)
    }
}
