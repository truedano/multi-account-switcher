package com.yang.multiaccountswitcher.domain

object ProfileNameMapper {
    private const val PREFIX = "account_"
    private val simpleSafeRegex = Regex("^[a-zA-Z0-9_]+$")

    fun toProfileName(accountId: String): String {
        val trimmed = accountId.trim()
        require(trimmed.isNotEmpty()) { "accountId 不可為空白" }

        if (simpleSafeRegex.matches(trimmed)) {
            return PREFIX + trimmed.lowercase()
        }

        val encoded = buildString {
            for (ch in trimmed) {
                when {
                    ch in 'a'..'z' || ch in '0'..'9' -> append(ch)
                    ch in 'A'..'Z' -> append(ch.lowercaseChar())
                    else -> {
                        append("_x")
                        append(ch.code.toString(16).padStart(2, '0'))
                        append('_')
                    }
                }
            }
        }
        return PREFIX + encoded
    }
}
