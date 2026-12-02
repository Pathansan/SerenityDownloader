package com.serenity.downloader.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.serenity.downloader.data.DownloadItem
import java.io.File

object DownloadFileHelper {

    /**
     * Saves a completed download either to a user-chosen SAF folder ([targetFolderUri])
     * or into the public Downloads/Serenity folder on Android 10+.
     */
    fun exportCompletedFile(
        context: Context,
        sourcePath: String,
        fileName: String,
        targetFolderUri: String?,
        categorizeSubfolders: Boolean = true
    ): String? {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists()) return null

        val mimeType = guessMimeType(fileName)

        if (!targetFolderUri.isNullOrBlank()) {
            val savedSafUri = exportToSafTree(
                context = context,
                sourceFile = sourceFile,
                fileName = fileName,
                mimeType = mimeType,
                treeUriString = targetFolderUri
            )
            if (savedSafUri != null) return savedSafUri
        }

        val subFolder = if (categorizeSubfolders) {
            val category = FileCategory.fromFileName(fileName)
            "Serenity/${category.label}"
        } else {
            "Serenity"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$subFolder")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            return runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri.toString()
            }.getOrNull()
        } else {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Serenity"
            )
            publicDir.mkdirs()
            val target = File(publicDir, fileName)
            return runCatching {
                sourceFile.copyTo(target, overwrite = true)
                Uri.fromFile(target).toString()
            }.getOrNull()
        }
    }

    private fun exportToSafTree(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        treeUriString: String
    ): String? {
        return runCatching {
            val treeUri = Uri.parse(treeUriString)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val resolver = context.contentResolver
            val createdUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                mimeType,
                fileName
            ) ?: return null

            resolver.openOutputStream(createdUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
            createdUri.toString()
        }.getOrNull()
    }

    fun formatTreeLabel(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            return docId.substringAfter(':', docId).ifBlank { "Selected folder" }
        }
        return treeUri.lastPathSegment ?: "Selected folder"
    }

    fun openDownloadedFile(context: Context, item: DownloadItem): Boolean {
        val intent = buildOpenFileIntent(context, item) ?: return false
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Open ${item.fileName}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
    }

    fun buildOpenFileIntent(context: Context, item: DownloadItem): Intent? {
        val mimeType = guessMimeType(item.fileName)
        val uri = resolveOpenableUri(context, item) ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun resolveOpenableUri(context: Context, item: DownloadItem): Uri? {
        if (!item.publicUri.isNullOrBlank()) {
            return Uri.parse(item.publicUri)
        }
        val localFile = File(item.destinationPath)
        if (localFile.exists()) {
            return FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                localFile
            )
        }
        return null
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }
}
