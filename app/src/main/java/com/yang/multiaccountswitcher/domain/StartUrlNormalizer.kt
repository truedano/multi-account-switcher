package com.yang.multiaccountswitcher.domain

import java.net.URI

object StartUrlNormalizer {
    private val allowedSchemes = setOf("http", "https")

    fun normalize(raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("起始網址不可為空白"))
        }
        if (trimmed.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("起始網址不可包含空白字元"))
        }

        val withScheme = if (trimmed.contains("://") || hasExplicitScheme(trimmed)) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = try {
            URI(withScheme)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("網址格式無效"))
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme == null || scheme !in allowedSchemes) {
            return Result.failure(IllegalArgumentException("僅支援 http 或 https 網址"))
        }
        if (uri.host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("網址缺少有效主機名稱"))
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
