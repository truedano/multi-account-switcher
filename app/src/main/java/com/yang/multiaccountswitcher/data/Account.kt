package com.yang.multiaccountswitcher.data

data class Account(
    val id: String,
    val displayName: String,
    val startUrl: String? = null,
    val lastUrl: String? = null,
    val sortOrder: Int,
)

data class AppSettings(
    val globalStartUrl: String? = null,
    val accounts: List<Account> = emptyList(),
)
