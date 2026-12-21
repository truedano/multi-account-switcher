package com.yang.multiaccountswitcher.web

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.yang.multiaccountswitcher.domain.UrlPolicy

enum class ExternalOpenFailure {
    NoAppFound,
    OpenFailed,
    InvalidIntent,
    NoMatchingApp,
    AppFailed,
}

sealed interface ExternalOpenResult {
    data object OpenedExternal : ExternalOpenResult
    data class FallbackInApp(val url: String) : ExternalOpenResult
    data class Failed(val failure: ExternalOpenFailure) : ExternalOpenResult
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
            ExternalOpenResult.Failed(ExternalOpenFailure.NoAppFound)
        } catch (_: Exception) {
            ExternalOpenResult.Failed(ExternalOpenFailure.OpenFailed)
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
                ExternalOpenResult.Failed(ExternalOpenFailure.InvalidIntent)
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
                ExternalOpenResult.Failed(ExternalOpenFailure.NoMatchingApp)
            }
        } catch (_: Exception) {
            ExternalOpenResult.Failed(ExternalOpenFailure.AppFailed)
        }
    }
}
