package com.yang.multiaccountswitcher.web

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.yang.multiaccountswitcher.domain.UrlPolicy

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
            require(scheme == "http" || scheme == "https") { "僅支援 http/https 檔案下載" }

            val filename = UrlPolicy.guessDownloadFilename(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(uri).apply {
                setTitle(filename)
                setDescription("多帳號切換下載中")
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
}
