package com.yang.multiaccountswitcher.domain

import com.yang.multiaccountswitcher.data.Account

object AccountOrderer {
    fun moveUp(accounts: List<Account>, accountId: String): List<Account> {
        val sorted = accounts.sortedBy { it.sortOrder }.toMutableList()
        val index = sorted.indexOfFirst { it.id == accountId }
        if (index > 0) {
            val item = sorted.removeAt(index)
            sorted.add(index - 1, item)
        }
        return normalize(sorted)
    }

    fun moveDown(accounts: List<Account>, accountId: String): List<Account> {
        val sorted = accounts.sortedBy { it.sortOrder }.toMutableList()
        val index = sorted.indexOfFirst { it.id == accountId }
        if (index in 0 until sorted.lastIndex) {
            val item = sorted.removeAt(index)
            sorted.add(index + 1, item)
        }
        return normalize(sorted)
    }

    fun normalize(accounts: List<Account>): List<Account> =
        accounts.mapIndexed { index, account -> account.copy(sortOrder = index) }

    fun reorder(accounts: List<Account>, orderedIds: List<String>): List<Account> {
        val byId = accounts.associateBy { it.id }
        val ordered = orderedIds.mapNotNull { byId[it] }
        val remaining = accounts.filterNot { it.id in orderedIds }
        return normalize(ordered + remaining)
    }
}
