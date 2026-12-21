package com.yang.multiaccountswitcher.web

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import com.yang.multiaccountswitcher.R
import com.yang.multiaccountswitcher.domain.UrlPolicy
import java.io.File
import java.io.FileOutputStream

object DownloadHelper {
    fun enqueue(
        context: Context,
        accountId: String,
        profileManager: ProfileManager,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        referer: String?,
    ): Result<String> {
        return runCatching {
            val uri = Uri.parse(url)
            val scheme = uri.scheme?.lowercase()
            require(scheme == "http" || scheme == "https") {
                context.getString(R.string.download_error_unsupported_scheme)
            }

            val filename = UrlPolicy.guessDownloadFilename(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(uri).apply {
                setTitle(filename)
                setDescription(context.getString(R.string.download_description))
                if (!mimeType.isNullOrBlank()) {
                    setMimeType(mimeType)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)

                if (profileManager.isMultiProfileSupported()) {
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
            downloadManager.enqueue(request)
            filename
        }
    }

    fun saveDataUrlToDownloads(
        context: Context,
        dataUrl: String,
        suggestedFilename: String,
        fallbackMimeType: String?,
    ): Result<String> {
        return runCatching {
            val commaIndex = dataUrl.indexOf(',')
            require(commaIndex > 5 && dataUrl.startsWith("data:", ignoreCase = true)) {
                "Invalid data URL"
            }
            val meta = dataUrl.substring(5, commaIndex)
            val payload = dataUrl.substring(commaIndex + 1)
            val mimeType = meta.substringBefore(';').ifBlank {
                fallbackMimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            }
            val isBase64 = meta.contains(";base64", ignoreCase = true)
            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
            val filename = UrlPolicy.guessDownloadFilename(
                url = "https://local/$suggestedFilename",
                contentDisposition = null,
                mimeType = mimeType,
            )
            saveBytesToDownloads(context, filename, mimeType, bytes).getOrThrow()
        }
    }

    fun saveBytesToDownloads(
        context: Context,
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    ): Result<String> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) {
                    "Failed to create download entry"
                }
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Failed to open output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val target = File(dir, filename)
                FileOutputStream(target).use { it.write(bytes) }
            }
            filename
        }
    }
}
