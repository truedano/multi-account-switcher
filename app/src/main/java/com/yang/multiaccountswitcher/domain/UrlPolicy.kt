package com.yang.multiaccountswitcher.domain

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface UrlBlockReason {
    data object Blank : UrlBlockReason
    data object RelativeOrInvalid : UrlBlockReason
    data object InvalidScheme : UrlBlockReason
    data class UnsafeScheme(val scheme: String) : UrlBlockReason
    data object InvalidHttp : UrlBlockReason
}

sealed interface UrlAction {
    data class OpenInApp(val url: String) : UrlAction
    data class OpenExternal(val url: String) : UrlAction
    data class OpenIntentUri(val rawUri: String) : UrlAction
    data class Block(val reason: UrlBlockReason) : UrlAction
}

object UrlPolicy {
    private val inAppSchemes = setOf("http", "https")
    private val allowedAboutUrls = setOf("about:blank", "about:srcdoc")
    private val blockedSchemes = setOf("javascript", "data", "file", "content")
    private val fallbackRegex = Regex("""S\.browser_fallback_url=([^;]+)""")
    private val filenameStarRegex = Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE)
    private val filenameRegex = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)

    fun normalizeStartUrl(raw: String): Result<String> = StartUrlNormalizer.normalize(raw)

    fun classify(rawUrl: String): UrlAction {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlAction.Block(UrlBlockReason.Blank)
        }

        val colonIndex = trimmed.indexOf(':')
        if (colonIndex <= 0) {
            return UrlAction.Block(UrlBlockReason.RelativeOrInvalid)
        }

        val scheme = trimmed.substring(0, colonIndex).lowercase()
        if (!scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
            return UrlAction.Block(UrlBlockReason.InvalidScheme)
        }

        return when {
            scheme == "about" -> {
                if (trimmed.lowercase() in allowedAboutUrls) {
                    UrlAction.OpenInApp(trimmed)
                } else {
                    UrlAction.Block(UrlBlockReason.UnsafeScheme(scheme))
                }
            }
            scheme == "blob" -> {
                val inner = trimmed.substringAfter(':', "")
                if (isPersistableLastUrl(inner)) {
                    UrlAction.OpenInApp(trimmed)
                } else {
                    UrlAction.Block(UrlBlockReason.UnsafeScheme(scheme))
                }
            }
            scheme in blockedSchemes -> UrlAction.Block(UrlBlockReason.UnsafeScheme(scheme))
            scheme == "intent" -> UrlAction.OpenIntentUri(trimmed)
            scheme in inAppSchemes -> {
                if (isPersistableLastUrl(trimmed)) {
                    UrlAction.OpenInApp(trimmed)
                } else {
                    UrlAction.Block(UrlBlockReason.InvalidHttp)
                }
            }
            else -> UrlAction.OpenExternal(trimmed)
        }
    }

    fun isPersistableLastUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase() ?: return false
        return scheme in inAppSchemes && !uri.host.isNullOrBlank()
    }

    fun extractFallbackUrl(intentUri: String): String? {
        val match = fallbackRegex.find(intentUri) ?: return null
        val decoded = try {
            URLDecoder.decode(match.groupValues[1], StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            return null
        }
        return decoded.takeIf { isPersistableLastUrl(it) }
    }

    fun guessDownloadFilename(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        extensionProvider: (String) -> String? = ::defaultExtensionForMimeType,
    ): String {
        val fromDisposition = contentDisposition?.let { header ->
            filenameStarRegex.find(header)?.groupValues?.getOrNull(1)?.let { encoded ->
                runCatching {
                    URLDecoder.decode(encoded.trim().trim('"'), StandardCharsets.UTF_8.name())
                }.getOrNull()
            } ?: filenameRegex.find(header)?.groupValues?.getOrNull(1)?.trim()
        }

        val trimmedUrl = url.trim()
        val isDataUrl = trimmedUrl.startsWith("data:", ignoreCase = true)
        val urlForPath = if (trimmedUrl.startsWith("blob:", ignoreCase = true)) {
            trimmedUrl.substringAfter(':', "")
        } else {
            trimmedUrl
        }
        val fromUrl = if (isDataUrl) {
            null
        } else {
            runCatching {
                URI(urlForPath).path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let { raw ->
                    URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
                }
            }.getOrNull()
        }

        val rawName = fromDisposition?.takeIf { it.isNotBlank() }
            ?: fromUrl
            ?: "download"

        val sanitized = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("""[<>:"|?*\u0000-\u001F]"""), "_")
            .trim()
            .trim('.')
            .ifEmpty { "download" }

        val effectiveMime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        val hasExtension = sanitized.substringAfterLast('.', "").let { ext ->
            sanitized.contains('.') && ext.isNotEmpty() && ext.length <= 10 && ext.all { it.isLetterOrDigit() }
        }
        if (hasExtension || effectiveMime.isNullOrBlank() || effectiveMime == "application/octet-stream") {
            return sanitized
        }

        val ext = extensionProvider(effectiveMime)
            ?.trim()
            ?.trimStart('.')
            ?.takeIf { it.isNotEmpty() }
            ?: return sanitized

        return "$sanitized.$ext"
    }

    private fun defaultExtensionForMimeType(mimeType: String): String? = when (mimeType.lowercase()) {
        "application/pdf" -> "pdf"
        "application/json" -> "json"
        "application/zip" -> "zip"
        "application/x-zip-compressed" -> "zip"
        "application/vnd.android.package-archive" -> "apk"
        "text/plain" -> "txt"
        "text/csv" -> "csv"
        "text/html" -> "html"
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/svg+xml" -> "svg"
        "audio/mpeg" -> "mp3"
        "audio/wav" -> "wav"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        else -> null
    }
}
