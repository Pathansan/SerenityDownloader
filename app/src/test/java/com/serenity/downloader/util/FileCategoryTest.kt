package com.serenity.downloader.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FileCategoryTest {

    @Test
    fun `categorizes extensions ignoring query params and fragments`() {
        assertEquals(FileCategory.VIDEOS, FileCategory.fromFileName("movie.MKV?token=123#t=10"))
        assertEquals(FileCategory.MUSIC, FileCategory.fromFileName("track.flac"))
        assertEquals(FileCategory.DOCUMENTS, FileCategory.fromFileName("manual.pdf"))
        assertEquals(FileCategory.APKS, FileCategory.fromFileName("app-release.apk"))
        assertEquals(FileCategory.ARCHIVES, FileCategory.fromFileName("backup.tar.gz"))
        assertEquals(FileCategory.OTHER, FileCategory.fromFileName("README"))
    }
}
