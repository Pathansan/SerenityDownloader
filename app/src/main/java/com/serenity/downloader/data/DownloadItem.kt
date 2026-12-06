package com.serenity.downloader.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val url: String,
    val fileName: String,
    val destinationPath: String,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val threadCount: Int = 4,
    val supportsRange: Boolean = false,
    val isTorrent: Boolean = false,
    val seeds: Int = 0,
    val peers: Int = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val publicUri: String? = null,
    val targetFolderUri: String? = null,
    val targetFolderLabel: String? = null,
    val userAgent: String? = null,
    val referer: String? = null,
    val cookies: String? = null,
    val errorMessage: String? = null,
    val scheduledAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
