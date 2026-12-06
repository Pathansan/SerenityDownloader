package com.serenity.downloader.engine

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class RemoteFileMetadata(
    val contentLength: Long,
    val supportsRange: Boolean,
    val suggestedFileName: String
)

class HttpMetadataProbe(private val client: OkHttpClient) {

    suspend fun probe(
        url: String,
        userAgent: String? = null,
        referer: String? = null,
        cookies: String? = null
    ): RemoteFileMetadata = withContext(Dispatchers.IO) {
        val headBuilder = Request.Builder()
            .url(url)
            .head()
        if (!userAgent.isNullOrBlank()) headBuilder.addHeader("User-Agent", userAgent)
        if (!referer.isNullOrBlank()) headBuilder.addHeader("Referer", referer)
        if (!cookies.isNullOrBlank()) headBuilder.addHeader("Cookie", cookies)

        runCatching {
            client.newCall(headBuilder.build()).execute().use { response ->
                if (response.isSuccessful) {
                    val length = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = response.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
                    val fileName = extractFileName(url, response)
                    if (length > 0L) {
                        return@withContext RemoteFileMetadata(length, acceptRanges, fileName)
                    }
                }
            }
        }

        // Fallback: probe with Range: bytes=0-0 for servers that block HEAD or omit Content-Length on HEAD
        val rangeBuilder = Request.Builder()
            .url(url)
            .addHeader("Range", "bytes=0-0")
            .get()
        if (!userAgent.isNullOrBlank()) rangeBuilder.addHeader("User-Agent", userAgent)
        if (!referer.isNullOrBlank()) rangeBuilder.addHeader("Referer", referer)
        if (!cookies.isNullOrBlank()) rangeBuilder.addHeader("Cookie", cookies)

        client.newCall(rangeBuilder.build()).execute().use { response ->
            val contentRange = response.header("Content-Range")
            val totalFromRange = contentRange?.substringAfterLast('/')?.toLongOrNull()
            val length = totalFromRange ?: response.header("Content-Length")?.toLongOrNull() ?: -1L
            val supportsRange = response.code == 206 ||
                response.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
            val fileName = extractFileName(url, response)
            RemoteFileMetadata(length, supportsRange, fileName)
        }
    }

    private fun extractFileName(url: String, response: Response): String {
        val disposition = response.header("Content-Disposition")
        if (!disposition.isNullOrBlank()) {
            val regex = Regex("""filename\*?=(?:UTF-8'')?"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
            val match = regex.find(disposition)?.groupValues?.getOrNull(1)?.trim()
            if (!match.isNullOrBlank()) {
                return sanitizeFileName(Uri.decode(match))
            }
        }

        val lastSegment = Uri.parse(url).lastPathSegment
        if (!lastSegment.isNullOrBlank()) {
            return sanitizeFileName(Uri.decode(lastSegment))
        }
        return "download_${System.currentTimeMillis()}"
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
}
