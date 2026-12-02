package com.serenity.downloader.util

import android.content.Context
import android.net.Uri
import com.serenity.downloader.data.DownloadItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

enum class ChecksumAlgorithm(val label: String, val jcaName: String) {
    SHA256("SHA-256", "SHA-256"),
    MD5("MD5", "MD5")
}

object ChecksumHelper {
    suspend fun computeHash(
        context: Context,
        item: DownloadItem,
        algorithm: ChecksumAlgorithm
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val stream: InputStream? = when {
                File(item.destinationPath).exists() -> File(item.destinationPath).inputStream()
                !item.publicUri.isNullOrBlank() -> context.contentResolver.openInputStream(Uri.parse(item.publicUri))
                else -> null
            }
            stream?.use { input ->
                val digest = MessageDigest.getInstance(algorithm.jcaName)
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        }.getOrNull()
    }
}
