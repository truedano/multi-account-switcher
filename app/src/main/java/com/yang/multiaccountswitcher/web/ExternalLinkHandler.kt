package com.yang.multiaccountswitcher.web

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.yang.multiaccountswitcher.domain.UrlPolicy

sealed interface ExternalOpenResult {
    data object OpenedExternal : ExternalOpenResult
    data class FallbackInApp(val url: String) : ExternalOpenResult
    data class Failed(val message: String) : ExternalOpenResult
}

object ExternalLinkHandler {
    fun openExternal(context: Context, rawUrl: String): ExternalOpenResult {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            ExternalOpenResult.OpenedExternal
        } catch (_: ActivityNotFoundException) {
            ExternalOpenResult.Failed("找不到可開啟此連結的 App")
        } catch (_: Exception) {
            ExternalOpenResult.Failed("無法開啟外部連結")
        }
    }

    fun openIntentUri(context: Context, rawIntentUri: String): ExternalOpenResult {
        val parsed = try {
            Intent.parseUri(rawIntentUri, Intent.URI_INTENT_SCHEME).apply {
                // Security hardening: strip explicit component/selector targeting
                component = null
                selector = null
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } catch (_: Exception) {
            val fallback = UrlPolicy.extractFallbackUrl(rawIntentUri)
            return if (fallback != null) {
                ExternalOpenResult.FallbackInApp(fallback)
            } else {
                ExternalOpenResult.Failed("無效的 intent 連結")
            }
        }

        return try {
            context.startActivity(parsed)
            ExternalOpenResult.OpenedExternal
        } catch (_: ActivityNotFoundException) {
            val fallback = UrlPolicy.extractFallbackUrl(rawIntentUri)
            if (fallback != null) {
                ExternalOpenResult.FallbackInApp(fallback)
            } else {
                ExternalOpenResult.Failed("找不到對應的 App 可開啟此連結")
            }
        } catch (_: Exception) {
            ExternalOpenResult.Failed("無法開啟外部 App")
        }
    }
}
