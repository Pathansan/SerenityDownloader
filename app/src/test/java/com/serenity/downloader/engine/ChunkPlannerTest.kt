package com.serenity.downloader.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ChunkPlannerTest {

    @Test
    fun `falls back to single chunk when range is unsupported`() {
        val chunks = ChunkPlanner.planChunks(
            downloadId = 1L,
            totalBytes = 10_000_000L,
            requestedThreads = 8,
            supportsRange = false
        )
        assertEquals(1, chunks.size)
        assertEquals(0L, chunks[0].startByte)
        assertEquals(9_999_999L, chunks[0].endByte)
    }

    @Test
    fun `splits large file into contiguous non-overlapping chunks`() {
        val total = 10L * 1024L * 1024L // 10 MB
        val chunks = ChunkPlanner.planChunks(
            downloadId = 42L,
            totalBytes = total,
            requestedThreads = 4,
            supportsRange = true
        )
        assertEquals(4, chunks.size)
        assertEquals(0L, chunks.first().startByte)
        assertEquals(total - 1L, chunks.last().endByte)

        for (i in 0 until chunks.size - 1) {
            assertEquals(chunks[i].endByte + 1L, chunks[i + 1].startByte)
        }
    }

    @Test
    fun `limits threads for small files`() {
        val total = 300L * 1024L // 300 KB
        val chunks = ChunkPlanner.planChunks(
            downloadId = 2L,
            totalBytes = total,
            requestedThreads = 16,
            supportsRange = true
        )
        assertEquals(1, chunks.size)
    }
}
