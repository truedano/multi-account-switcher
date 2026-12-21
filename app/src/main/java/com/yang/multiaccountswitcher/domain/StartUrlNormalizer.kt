package com.yang.multiaccountswitcher.domain

import java.net.URI

enum class StartUrlError {
    Blank,
    ContainsWhitespace,
    InvalidFormat,
    UnsupportedScheme,
    MissingHost,
}

class InvalidStartUrlException(
    val error: StartUrlError,
    message: String,
) : IllegalArgumentException(message)

object StartUrlNormalizer {
    private val allowedSchemes = setOf("http", "https")

    fun normalize(raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(
                InvalidStartUrlException(StartUrlError.Blank, "Start URL cannot be blank"),
            )
        }
        if (trimmed.any { it.isWhitespace() }) {
            return Result.failure(
                InvalidStartUrlException(
                    StartUrlError.ContainsWhitespace,
                    "Start URL cannot contain whitespace",
                ),
            )
        }

        val withScheme = if (trimmed.contains("://") || hasExplicitScheme(trimmed)) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = try {
            URI(withScheme)
        } catch (_: Exception) {
            return Result.failure(
                InvalidStartUrlException(StartUrlError.InvalidFormat, "Invalid URL format"),
            )
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme == null || scheme !in allowedSchemes) {
            return Result.failure(
                InvalidStartUrlException(
                    StartUrlError.UnsupportedScheme,
                    "Only http or https URLs are supported",
                ),
            )
        }
        if (uri.host.isNullOrBlank()) {
            return Result.failure(
                InvalidStartUrlException(
                    StartUrlError.MissingHost,
                    "URL is missing a valid hostname",
                ),
            )
        }
        return Result.success(uri.toString())
    }

    private fun hasExplicitScheme(input: String): Boolean {
        val colonIndex = input.indexOf(':')
        if (colonIndex <= 0) return false
        val beforeColon = input.substring(0, colonIndex)
        return beforeColon.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
    }
}
