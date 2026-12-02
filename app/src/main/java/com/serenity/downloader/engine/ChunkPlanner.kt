package com.serenity.downloader.engine

import com.serenity.downloader.data.DownloadChunk

object ChunkPlanner {
    private const val MIN_CHUNK_SIZE_BYTES = 256L * 1024L // 256 KB

    /**
     * Splits [totalBytes] into non-overlapping [DownloadChunk] segments.
     * Falls back to a single chunk when range requests are unsupported or the file is small.
     */
    fun planChunks(
        downloadId: Long,
        totalBytes: Long,
        requestedThreads: Int,
        supportsRange: Boolean
    ): List<DownloadChunk> {
        if (!supportsRange || totalBytes <= 0L) {
            return listOf(
                DownloadChunk(
                    downloadId = downloadId,
                    chunkIndex = 0,
                    startByte = 0L,
                    endByte = if (totalBytes > 0L) totalBytes - 1L else -1L,
                    currentByte = 0L
                )
            )
        }

        val maxUsefulThreads = (totalBytes / MIN_CHUNK_SIZE_BYTES).toInt().coerceAtLeast(1)
        val effectiveThreads = requestedThreads.coerceIn(1, 16).coerceAtMost(maxUsefulThreads)

        if (effectiveThreads == 1) {
            return listOf(
                DownloadChunk(
                    downloadId = downloadId,
                    chunkIndex = 0,
                    startByte = 0L,
                    endByte = totalBytes - 1L,
                    currentByte = 0L
                )
            )
        }

        val chunkSize = totalBytes / effectiveThreads
        return (0 until effectiveThreads).map { index ->
            val start = index * chunkSize
            val end = if (index == effectiveThreads - 1) totalBytes - 1L else (start + chunkSize - 1L)
            DownloadChunk(
                downloadId = downloadId,
                chunkIndex = index,
                startByte = start,
                endByte = end,
                currentByte = start
            )
        }
    }
}
