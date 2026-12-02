package com.serenity.downloader.util

enum class FileCategory(val label: String) {
    ALL("All Types"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    DOCUMENTS("Documents"),
    APKS("APKs"),
    ARCHIVES("Archives"),
    OTHER("Other");

    companion object {
        private val videoExts = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "m3u8")
        private val musicExts = setOf("mp3", "m4a", "flac", "wav", "ogg", "aac", "opus")
        private val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "csv")
        private val apkExts = setOf("apk", "xapk", "apkm", "aab")
        private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")

        fun fromFileName(fileName: String): FileCategory {
            val clean = fileName.substringBefore('?').substringBefore('#')
            val ext = clean.substringAfterLast('.', "").lowercase()
            return when (ext) {
                in videoExts -> VIDEOS
                in musicExts -> MUSIC
                in docExts -> DOCUMENTS
                in apkExts -> APKS
                in archiveExts -> ARCHIVES
                else -> OTHER
            }
        }
    }
}
