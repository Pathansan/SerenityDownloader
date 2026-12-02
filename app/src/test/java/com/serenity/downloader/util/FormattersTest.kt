package com.serenity.downloader.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun `formats bytes across units`() {
        assertEquals("512 B", Formatters.formatBytes(512L))
        assertEquals("1.0 KB", Formatters.formatBytes(1024L))
        assertEquals("1.0 MB", Formatters.formatBytes(1024L * 1024L))
        assertEquals("1.00 GB", Formatters.formatBytes(1024L * 1024L * 1024L))
    }

    @Test
    fun `formats eta accurately`() {
        assertEquals("45s", Formatters.formatEta(450L, 0L, 10L))
        assertEquals("2m 0s", Formatters.formatEta(1200L, 0L, 10L))
        assertEquals("--", Formatters.formatEta(-1L, 0L, 10L))
    }
}
