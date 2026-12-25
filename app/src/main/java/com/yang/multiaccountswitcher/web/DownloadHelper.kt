package com.yang.multiaccountswitcher.web

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.yang.multiaccountswitcher.R
import com.yang.multiaccountswitcher.domain.UrlPolicy
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

data class EnqueuedDownload(
    val downloadId: Long,
    val filename: String,
)

data class SavedDownload(
    val filename: String,
    val uri: Uri,
    val mimeType: String,
)

sealed interface DownloadStatusResult {
    data class Success(
        val filename: String,
        val uri: Uri?,
        val mimeType: String?,
    ) : DownloadStatusResult

    data class Failed(
        val filename: String,
        val reason: String,
    ) : DownloadStatusResult
}

data class ActiveDownloadProgress(
    val id: String,
    val filename: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
)

class BlobDownloadStream(
    val filename: String,
    val uri: Uri,
    val mimeType: String,
    val totalBytes: Long = -1L,
    private val outputStream: OutputStream,
    private val resolver: ContentResolver?,
    private val file: File?,
    private val maxBytes: Long = DownloadHelper.MAX_BLOB_STREAM_BYTES,
) {
    private var closed = false
    private var bytesWritten = 0L

    @Synchronized
    fun currentBytesWritten(): Long = bytesWritten

    @Synchronized
    fun writeBase64Chunk(base64Chunk: String) {
        check(!closed) { "Stream already closed" }
        require(base64Chunk.length <= DownloadHelper.BLOB_CHUNK_BYTES * 2) {
            "Chunk exceeds maximum allowed size"
        }
        val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
        require(bytesWritten + bytes.size.toLong() <= maxBytes) {
            "Download exceeds maximum allowed size"
        }
        outputStream.write(bytes)
        bytesWritten += bytes.size.toLong()
    }

    @Synchronized
    fun finish(): SavedDownload {
        check(!closed) { "Stream already closed" }
        closed = true
        outputStream.flush()
        outputStream.close()
        if (resolver != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, values, null, null)
        }
        return SavedDownload(filename = filename, uri = uri, mimeType = mimeType)
    }

    @Synchronized
    fun abort() {
        if (closed) return
        closed = true
        runCatching { outputStream.close() }
        if (resolver != null) {
            runCatching { resolver?.delete(uri, null, null) }
        } else if (file != null) {
            runCatching { file?.delete() }
        }
    }
}

object DownloadHelper {
    const val MAX_INLINE_BYTES = 20L * 1024L * 1024L
    const val MAX_INLINE_MB = 20
    const val MAX_BLOB_STREAM_BYTES = 256L * 1024L * 1024L
    const val MAX_BLOB_STREAM_MB = 256
    const val BLOB_CHUNK_BYTES = 1024 * 1024

    fun openBlobDownloadStream(
        context: Context,
        suggestedFilename: String?,
        fallbackMimeType: String?,
        totalBytes: Long = -1L,
    ): Result<BlobDownloadStream> {
        return runCatching {
            if (!hasLegacyStoragePermission(context)) {
                error(context.getString(R.string.browser_download_permission_denied))
            }
            val mimeType = fallbackMimeType
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "application/octet-stream"
            val baseName = suggestedFilename?.takeIf { it.isNotBlank() } ?: "download"
            val filename = UrlPolicy.guessDownloadFilename(
                url = "https://local/$baseName",
                contentDisposition = null,
                mimeType = mimeType,
                extensionProvider = { mime ->
                    MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val insertedUri = checkNotNull(
                    resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values),
                ) {
                    "Failed to create download entry"
                }
                val out = try {
                    resolver.openOutputStream(insertedUri) ?: error("Failed to open output stream")
                } catch (e: Exception) {
                    runCatching { resolver.delete(insertedUri, null, null) }
                    throw e
                }
                BlobDownloadStream(
                    filename = filename,
                    uri = insertedUri,
                    mimeType = mimeType,
                    totalBytes = totalBytes,
                    outputStream = out,
                    resolver = resolver,
                    file = null,
                )
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val target = uniqueFileIn(dir, filename)
                val out = FileOutputStream(target)
                val uri = try {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        target,
                    )
                } catch (e: Exception) {
                    runCatching { out.close() }
                    runCatching { target.delete() }
                    throw e
                }
                BlobDownloadStream(
                    filename = filename,
                    uri = uri,
                    mimeType = mimeType,
                    totalBytes = totalBytes,
                    outputStream = out,
                    resolver = null,
                    file = target,
                )
            }
        }
    }

    fun hasLegacyStoragePermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun guessFilename(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
    ): String {
        return UrlPolicy.guessDownloadFilename(
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            extensionProvider = { mime ->
                MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            },
        )
    }

    fun enqueue(
        context: Context,
        accountId: String,
        profileManager: ProfileManager,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        referer: String?,
    ): Result<EnqueuedDownload> {
        return runCatching {
            val uri = Uri.parse(url)
            val scheme = uri.scheme?.lowercase()
            require(scheme == "http" || scheme == "https") {
                context.getString(R.string.download_error_unsupported_scheme)
            }

            if (!hasLegacyStoragePermission(context)) {
                error(context.getString(R.string.browser_download_permission_denied))
            }

            val filename = guessFilename(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(uri).apply {
                setTitle(filename)
                setDescription(context.getString(R.string.download_description))
                if (!mimeType.isNullOrBlank()) {
                    setMimeType(mimeType)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)

                if (scheme == "https" && profileManager.isMultiProfileSupported()) {
                    val cookie = profileManager.getOrCreateProfile(accountId).cookieManager.getCookie(url)
                    if (!cookie.isNullOrBlank()) {
                        addRequestHeader("Cookie", cookie)
                    }
                }
                if (!userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }
                if (!referer.isNullOrBlank()) {
                    addRequestHeader("Referer", referer)
                }
            }

            val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = downloadManager.enqueue(request)
            EnqueuedDownload(downloadId = downloadId, filename = filename)
        }
    }

    fun saveDataUrlToDownloads(
        context: Context,
        dataUrl: String,
        suggestedFilename: String?,
        fallbackMimeType: String?,
    ): Result<SavedDownload> {
        return runCatching {
            if (!hasLegacyStoragePermission(context)) {
                error(context.getString(R.string.browser_download_permission_denied))
            }

            val commaIndex = dataUrl.indexOf(',')
            require(commaIndex > 5 && dataUrl.startsWith("data:", ignoreCase = true)) {
                context.getString(R.string.browser_download_unsupported)
            }
            val meta = dataUrl.substring(5, commaIndex)
            val payload = dataUrl.substring(commaIndex + 1)
            val mimeType = meta.substringBefore(';').trim().ifBlank {
                fallbackMimeType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }
                    ?: "application/octet-stream"
            }
            val isBase64 = meta.contains(";base64", ignoreCase = true)

            val estimatedBytes = if (isBase64) (payload.length.toLong() * 3L) / 4L else payload.length.toLong()
            if (estimatedBytes > MAX_INLINE_BYTES) {
                error(context.getString(R.string.browser_download_too_large, MAX_INLINE_MB))
            }

            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
            if (bytes.size.toLong() > MAX_INLINE_BYTES) {
                error(context.getString(R.string.browser_download_too_large, MAX_INLINE_MB))
            }

            val baseName = suggestedFilename?.takeIf { it.isNotBlank() } ?: "download"
            val filename = UrlPolicy.guessDownloadFilename(
                url = "https://local/$baseName",
                contentDisposition = null,
                mimeType = mimeType,
                extensionProvider = { mime ->
                    MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                },
            )
            saveBytesToDownloads(context, filename, mimeType, bytes).getOrThrow()
        }
    }

    fun saveBytesToDownloads(
        context: Context,
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    ): Result<SavedDownload> {
        return runCatching {
            if (!hasLegacyStoragePermission(context)) {
                error(context.getString(R.string.browser_download_permission_denied))
            }

            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val insertedUri = checkNotNull(
                    resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values),
                ) {
                    "Failed to create download entry"
                }
                try {
                    resolver.openOutputStream(insertedUri)?.use { it.write(bytes) }
                        ?: error("Failed to open output stream")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(insertedUri, values, null, null)
                } catch (e: Exception) {
                    runCatching { resolver.delete(insertedUri, null, null) }
                    throw e
                }
                insertedUri
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val target = uniqueFileIn(dir, filename)
                FileOutputStream(target).use { it.write(bytes) }
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    target,
                )
            }
            SavedDownload(filename = filename, uri = uri, mimeType = mimeType)
        }
    }

    fun queryActiveDownloads(
        context: Context,
        downloadIds: Set<Long>,
    ): List<ActiveDownloadProgress> {
        if (downloadIds.isEmpty()) return emptyList()
        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query()
            .setFilterById(*downloadIds.toLongArray())
            .setFilterByStatus(
                DownloadManager.STATUS_PENDING or
                    DownloadManager.STATUS_RUNNING or
                    DownloadManager.STATUS_PAUSED,
            )
        val items = mutableListOf<ActiveDownloadProgress>()
        runCatching {
            downloadManager.query(query)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
                val titleIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                while (cursor.moveToNext()) {
                    if (idIdx < 0) continue
                    val id = cursor.getLong(idIdx)
                    val title = if (titleIdx >= 0) {
                        cursor.getString(titleIdx)?.takeIf { it.isNotBlank() } ?: "download"
                    } else {
                        "download"
                    }
                    val downloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx).coerceAtLeast(0L) else 0L
                    val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                    items.add(
                        ActiveDownloadProgress(
                            id = "dm:$id",
                            filename = title,
                            bytesDownloaded = downloaded,
                            totalBytes = total,
                        ),
                    )
                }
            }
        }
        return items
    }

    fun formatDownloadSize(bytes: Long): String {
        if (bytes < 0L) return ""
        return when {
            bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun queryCompletedDownload(context: Context, downloadId: Long): DownloadStatusResult? {
        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(downloadId)
        downloadManager.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val titleIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
            val reasonIndex = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
            val mimeIndex = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)

            val status = if (statusIndex >= 0) cursor.getInt(statusIndex) else return null
            val title = if (titleIndex >= 0) {
                cursor.getString(titleIndex)?.takeIf { it.isNotBlank() } ?: "download"
            } else {
                "download"
            }
            val mimeType = if (mimeIndex >= 0) cursor.getString(mimeIndex) else null

            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> DownloadStatusResult.Success(
                    filename = title,
                    uri = runCatching { downloadManager.getUriForDownloadedFile(downloadId) }.getOrNull(),
                    mimeType = mimeType,
                )
                DownloadManager.STATUS_FAILED -> {
                    val reasonCode = if (reasonIndex >= 0) cursor.getInt(reasonIndex) else -1
                    DownloadStatusResult.Failed(
                        filename = title,
                        reason = formatFailureReason(context, reasonCode),
                    )
                }
                else -> null
            }
        }
        return null
    }

    fun openDownloadedFile(
        context: Context,
        uri: Uri,
        mimeType: String?,
        filename: String? = null,
    ): Boolean {
        val ext = filename
            ?.substringAfterLast('.', "")
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
        val mimeFromExt = ext?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        val primaryMime = listOf(
            mimeType,
            runCatching { context.contentResolver.getType(uri) }.getOrNull(),
            mimeFromExt,
        ).firstOrNull {
            !it.isNullOrBlank() && !it.equals("application/octet-stream", ignoreCase = true)
        }?.substringBefore(';')?.trim()

        val candidateMimes = buildList {
            if (!primaryMime.isNullOrBlank()) add(primaryMime)
            if (ext in TEXT_LIKE_EXTENSIONS && primaryMime != "text/plain") {
                add("text/plain")
            }
            add("*/*")
        }.distinct()

        for (candidateMime in candidateMimes) {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, candidateMime)
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            val opened = try {
                context.startActivity(viewIntent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: Exception) {
                false
            }
            if (opened) return true
        }

        return try {
            val downloadsIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(downloadsIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private val TEXT_LIKE_EXTENSIONS = setOf(
        "md", "markdown", "txt", "log", "json", "csv", "yaml", "yml", "xml", "ini", "toml",
    )

    private fun formatFailureReason(context: Context, reasonCode: Int): String = when (reasonCode) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> context.getString(R.string.download_error_insufficient_space)
        DownloadManager.ERROR_CANNOT_RESUME,
        DownloadManager.ERROR_HTTP_DATA_ERROR,
        DownloadManager.ERROR_TOO_MANY_REDIRECTS,
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE,
        -> context.getString(R.string.download_error_network)
        in 400..599 -> context.getString(R.string.download_error_http, reasonCode)
        else -> context.getString(R.string.download_error_unknown)
    }

    private fun uniqueFileIn(dir: File, filename: String): File {
        val candidate = File(dir, filename)
        if (!candidate.exists()) return candidate
        val dotIndex = filename.lastIndexOf('.')
        val stem = if (dotIndex > 0) filename.substring(0, dotIndex) else filename
        val ext = if (dotIndex > 0) filename.substring(dotIndex) else ""
        var index = 1
        while (true) {
            val next = File(dir, "$stem ($index)$ext")
            if (!next.exists()) return next
            index++
        }
    }
}
