package com.serenity.downloader.engine

import android.content.Context
import com.serenity.downloader.data.DownloadChunk
import com.serenity.downloader.data.DownloadDao
import com.serenity.downloader.data.DownloadItem
import com.serenity.downloader.data.DownloadStatus
import com.serenity.downloader.data.SerenityPreferences
import com.serenity.downloader.service.DownloadNotificationHelper
import com.serenity.downloader.util.DownloadFileHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class MultiThreadDownloader(
    private val context: Context,
    private val client: OkHttpClient,
    private val dao: DownloadDao,
    private val probe: HttpMetadataProbe,
    private val preferences: SerenityPreferences
) {
    companion object {
        private const val BUFFER_SIZE = 16 * 1024
        private const val PROGRESS_UPDATE_INTERVAL_MS = 500L
    }

    suspend fun execute(
        item: DownloadItem,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean
    ) = withContext(Dispatchers.IO) {
        var currentItem = item
        try {
            // Probe remote metadata if we don't have totalBytes yet
            if (currentItem.totalBytes <= 0L) {
                val metadata = probe.probe(
                    url = currentItem.url,
                    userAgent = currentItem.userAgent,
                    referer = currentItem.referer,
                    cookies = currentItem.cookies
                )
                currentItem = currentItem.copy(
                    totalBytes = metadata.contentLength,
                    supportsRange = metadata.supportsRange,
                    status = DownloadStatus.DOWNLOADING,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
                dao.updateDownload(currentItem)
            } else {
                currentItem = currentItem.copy(
                    status = DownloadStatus.DOWNLOADING,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
                dao.updateDownload(currentItem)
            }

            val outputFile = File(currentItem.destinationPath)
            outputFile.parentFile?.mkdirs()

            if (currentItem.totalBytes > 0L) {
                val usableBytes = outputFile.parentFile?.usableSpace ?: Long.MAX_VALUE
                val existingBytes = if (outputFile.exists()) outputFile.length() else 0L
                val neededBytes = (currentItem.totalBytes - existingBytes).coerceAtLeast(0L)
                if (usableBytes < neededBytes) {
                    throw IOException("Insufficient storage space")
                }
                RandomAccessFile(outputFile, "rw").use { raf ->
                    if (raf.length() != currentItem.totalBytes) {
                        raf.setLength(currentItem.totalBytes)
                    }
                }
            }

            var chunks = dao.getChunksForDownload(currentItem.id)
            if (chunks.isEmpty()) {
                chunks = ChunkPlanner.planChunks(
                    downloadId = currentItem.id,
                    totalBytes = currentItem.totalBytes,
                    requestedThreads = currentItem.threadCount,
                    supportsRange = currentItem.supportsRange
                )
                dao.insertChunks(chunks)
            }

            val alreadyDownloaded = chunks.sumOf { chunk ->
                (chunk.currentByte - chunk.startByte).coerceAtLeast(0L)
            }
            val totalDownloaded = AtomicLong(alreadyDownloaded)
            val chunkPositions = chunks.associate { it.chunkIndex to AtomicLong(it.currentByte) }

            coroutineScope {
                val reporterJob = launch {
                    var lastBytes = totalDownloaded.get()
                    var lastTime = System.currentTimeMillis()
                    while (isActive && !pauseSignal.get() && !cancelSignal.get()) {
                        delay(PROGRESS_UPDATE_INTERVAL_MS)
                        val now = System.currentTimeMillis()
                        val elapsedMs = (now - lastTime).coerceAtLeast(1L)
                        val currentBytes = totalDownloaded.get()
                        val speed = ((currentBytes - lastBytes) * 1000L) / elapsedMs

                        chunkPositions.forEach { (idx, pos) ->
                            dao.updateChunkProgress(currentItem.id, idx, pos.get())
                        }
                        dao.updateDownload(
                            currentItem.copy(
                                downloadedBytes = currentBytes,
                                speedBytesPerSec = speed.coerceAtLeast(0L),
                                status = DownloadStatus.DOWNLOADING,
                                updatedAt = now
                            )
                        )
                        lastBytes = currentBytes
                        lastTime = now
                    }
                }

                try {
                    val activeChunks = chunks.filterNot { it.isCompleted }
                    val chunkCount = activeChunks.size.coerceAtLeast(1)
                    activeChunks.map { chunk ->
                        async(Dispatchers.IO) {
                            downloadChunk(
                                item = currentItem,
                                outputFile = outputFile,
                                chunk = chunk,
                                activeThreadCount = chunkCount,
                                supportsRange = currentItem.supportsRange && currentItem.totalBytes > 0L,
                                chunkPos = chunkPositions.getValue(chunk.chunkIndex),
                                totalDownloaded = totalDownloaded,
                                pauseSignal = pauseSignal,
                                cancelSignal = cancelSignal
                            )
                        }
                    }.awaitAll()
                } finally {
                    reporterJob.cancel()
                }
            }

            // Persist final chunk positions
            chunkPositions.forEach { (idx, pos) ->
                dao.updateChunkProgress(currentItem.id, idx, pos.get())
            }

            val finalBytes = totalDownloaded.get()
            when {
                cancelSignal.get() -> {
                    outputFile.delete()
                    dao.deleteChunksForDownload(currentItem.id)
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
                    dao.updateDownload(
                        currentItem.copy(
                            downloadedBytes = finalBytes,
                            speedBytesPerSec = 0L,
                            status = DownloadStatus.PAUSED,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                else -> {
                    val settings = preferences.settings.value
                    val targetFolderUri = currentItem.targetFolderUri ?: settings.defaultSaveFolderUri
                    val shouldExport = !targetFolderUri.isNullOrBlank() || settings.autoExportToDownloads
                    val publicUri = if (shouldExport) {
                        DownloadFileHelper.exportCompletedFile(
                            context = context,
                            sourcePath = currentItem.destinationPath,
                            fileName = currentItem.fileName,
                            targetFolderUri = targetFolderUri,
                            categorizeSubfolders = settings.categorizeSubfolders
                        )
                    } else {
                        null
                    }
                    val completedItem = currentItem.copy(
                        totalBytes = if (currentItem.totalBytes > 0L) currentItem.totalBytes else finalBytes,
                        downloadedBytes = finalBytes,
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
            if (cancelSignal.get()) {
                File(currentItem.destinationPath).delete()
                dao.deleteChunksForDownload(currentItem.id)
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
            val failedItem = currentItem.copy(
                speedBytesPerSec = 0L,
                status = DownloadStatus.FAILED,
                errorMessage = e.localizedMessage ?: "Download failed",
                updatedAt = System.currentTimeMillis()
            )
            dao.updateDownload(failedItem)
            DownloadNotificationHelper.showFailed(context, failedItem)
        }
    }

    private suspend fun downloadChunk(
        item: DownloadItem,
        outputFile: File,
        chunk: DownloadChunk,
        activeThreadCount: Int,
        supportsRange: Boolean,
        chunkPos: AtomicLong,
        totalDownloaded: AtomicLong,
        pauseSignal: AtomicBoolean,
        cancelSignal: AtomicBoolean
    ) {
        val maxRetries = preferences.settings.value.maxRetries
        var attempt = 0
        var lastError: IOException? = null
        while (attempt <= maxRetries && !pauseSignal.get() && !cancelSignal.get()) {
            try {
                if (!supportsRange) {
                    val previous = chunkPos.getAndSet(0L)
                    if (previous > 0L) {
                        totalDownloaded.addAndGet(-previous)
                    }
                    dao.updateChunkProgress(item.id, chunk.chunkIndex, 0L)
                }

                val startFrom = chunkPos.get()
                if (chunk.endByte >= 0 && startFrom > chunk.endByte) return

                val requestBuilder = Request.Builder().url(item.url)
                if (!item.userAgent.isNullOrBlank()) {
                    requestBuilder.addHeader("User-Agent", item.userAgent)
                }
                if (!item.referer.isNullOrBlank()) {
                    requestBuilder.addHeader("Referer", item.referer)
                }
                if (!item.cookies.isNullOrBlank()) {
                    requestBuilder.addHeader("Cookie", item.cookies)
                }
                if (supportsRange && chunk.endByte >= 0) {
                    requestBuilder.addHeader("Range", "bytes=$startFrom-${chunk.endByte}")
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        throw IOException("HTTP ${response.code}: ${response.message}")
                    }
                    if (supportsRange && chunk.endByte >= 0 && response.code != 206) {
                        throw IOException("Server did not honor byte-range request (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IOException("Empty response body")
                    val buffer = ByteArray(BUFFER_SIZE)

                    RandomAccessFile(outputFile, "rw").use { raf ->
                        raf.seek(if (supportsRange) startFrom else 0L)
                        body.byteStream().use { input ->
                            var windowStart = System.currentTimeMillis()
                            var windowBytes = 0L
                            while (!pauseSignal.get() && !cancelSignal.get()) {
                                val bytesRead = input.read(buffer)
                                if (bytesRead == -1) break
                                raf.write(buffer, 0, bytesRead)
                                chunkPos.addAndGet(bytesRead.toLong())
                                totalDownloaded.addAndGet(bytesRead.toLong())

                                val limitKbps = preferences.settings.value.speedLimitKbps
                                if (limitKbps > 0) {
                                    windowBytes += bytesRead
                                    val perThreadBytesPerSec = ((limitKbps * 1024L) / activeThreadCount).coerceAtLeast(1024L)
                                    val expectedMs = (windowBytes * 1000L) / perThreadBytesPerSec
                                    val elapsedMs = System.currentTimeMillis() - windowStart
                                    if (expectedMs > elapsedMs) {
                                        delay((expectedMs - elapsedMs).coerceAtMost(500L))
                                    }
                                    if (elapsedMs >= 1_000L) {
                                        windowStart = System.currentTimeMillis()
                                        windowBytes = 0L
                                    }
                                }
                            }
                        }
                    }
                }
                return
            } catch (ioe: IOException) {
                lastError = ioe
                attempt++
                if (attempt <= maxRetries && !pauseSignal.get() && !cancelSignal.get()) {
                    delay(attempt * 1_000L)
                }
            }
        }
        if (lastError != null && !pauseSignal.get() && !cancelSignal.get()) {
            throw lastError
        }
    }
}
