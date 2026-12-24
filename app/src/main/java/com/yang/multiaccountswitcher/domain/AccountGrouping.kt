package com.yang.multiaccountswitcher.domain

import com.yang.multiaccountswitcher.data.Account
import java.net.URI

enum class AccountGroupingMode {
    NONE,
    BY_GROUP,
    BY_SERVICE,
}

data class AccountSection(
    val key: String,
    val label: String?,
    val accounts: List<Account>,
)

object AccountGrouping {
    fun detectServiceLabel(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val host = runCatching { URI(trimmed).host?.lowercase() }.getOrNull()
            ?.removePrefix("www.")
            ?.removePrefix("m.")
            ?.removePrefix("mobile.")
            ?.takeIf { it.isNotBlank() }
            ?: return null

        return when {
            host == "instagram.com" || host.endsWith(".instagram.com") -> "Instagram"
            host == "threads.net" || host.endsWith(".threads.net") ||
                host == "threads.com" || host.endsWith(".threads.com") -> "Threads"
            host == "facebook.com" || host.endsWith(".facebook.com") ||
                host == "fb.com" || host.endsWith(".fb.com") -> "Facebook"
            host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "youtu.be" -> "YouTube"
            host == "x.com" || host == "twitter.com" ||
                host.endsWith(".twitter.com") -> "X"
            host == "tiktok.com" || host.endsWith(".tiktok.com") -> "TikTok"
            host == "chatgpt.com" || host == "chat.openai.com" -> "ChatGPT"
            host == "claude.ai" -> "Claude"
            host == "gemini.google.com" -> "Gemini"
            host == "google.com" || host.endsWith(".google.com") -> "Google"
            else -> host
        }
    }

    fun buildSections(
        accounts: List<Account>,
        globalStartUrl: String?,
        mode: AccountGroupingMode,
    ): List<AccountSection> {
        if (mode == AccountGroupingMode.NONE) {
            return listOf(AccountSection(key = "all", label = null, accounts = accounts))
        }

        val grouped = linkedMapOf<String, Pair<String?, MutableList<Account>>>()
        for (account in accounts) {
            val label = when (mode) {
                AccountGroupingMode.BY_GROUP -> account.group?.trim()?.takeIf { it.isNotEmpty() }
                AccountGroupingMode.BY_SERVICE -> {
                    val effectiveUrl = account.startUrl?.takeIf { it.isNotBlank() }
                        ?: account.lastUrl?.takeIf { it.isNotBlank() }
                        ?: globalStartUrl
                    detectServiceLabel(effectiveUrl)
                }
                AccountGroupingMode.NONE -> null
            }
            val key = if (label != null) "${mode.name}:$label" else "${mode.name}:__none__"
            grouped.getOrPut(key) { label to mutableListOf() }.second.add(account)
        }

        return grouped.entries
            .sortedWith(
                compareBy<Map.Entry<String, Pair<String?, MutableList<Account>>>> { it.value.first == null }
                    .thenBy { it.value.first?.lowercase().orEmpty() },
            )
            .map { (key, value) ->
                AccountSection(
                    key = key,
                    label = value.first,
                    accounts = value.second,
                )
            }
    }
}
