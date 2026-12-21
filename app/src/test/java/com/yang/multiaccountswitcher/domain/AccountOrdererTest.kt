package com.yang.multiaccountswitcher.domain

import com.yang.multiaccountswitcher.data.Account
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountOrdererTest {

    private fun sampleAccounts(): List<Account> = (0 until 4).map { index ->
        Account(
            id = "acc_0${index + 1}",
            displayName = "帳號 ${index + 1}",
            sortOrder = index,
        )
    }

    @Test
    fun moveUp_swapsWithPreviousAndNormalizesSortOrder() {
        val result = AccountOrderer.moveUp(sampleAccounts(), "acc_03")

        assertEquals(listOf("acc_01", "acc_03", "acc_02", "acc_04"), result.map { it.id })
        assertEquals(listOf(0, 1, 2, 3), result.map { it.sortOrder })
    }

    @Test
    fun moveDown_swapsWithNextAndNormalizesSortOrder() {
        val result = AccountOrderer.moveDown(sampleAccounts(), "acc_02")

        assertEquals(listOf("acc_01", "acc_03", "acc_02", "acc_04"), result.map { it.id })
        assertEquals(listOf(0, 1, 2, 3), result.map { it.sortOrder })
    }

    @Test
    fun moveUp_firstAccount_isNoOp() {
        val result = AccountOrderer.moveUp(sampleAccounts(), "acc_01")
        assertEquals(listOf("acc_01", "acc_02", "acc_03", "acc_04"), result.map { it.id })
    }

    @Test
    fun moveDown_lastAccount_isNoOp() {
        val result = AccountOrderer.moveDown(sampleAccounts(), "acc_04")
        assertEquals(listOf("acc_01", "acc_02", "acc_03", "acc_04"), result.map { it.id })
    }

    @Test
    fun moveUp_unknownAccount_keepsExistingOrder() {
        val result = AccountOrderer.moveUp(sampleAccounts(), "unknown")
        assertEquals(listOf("acc_01", "acc_02", "acc_03", "acc_04"), result.map { it.id })
    }

    @Test
    fun reorder_appliesGivenIdsAndKeepsRemainingInOrder() {
        val result = AccountOrderer.reorder(sampleAccounts(), listOf("acc_03", "acc_01"))
        assertEquals(listOf("acc_03", "acc_01", "acc_02", "acc_04"), result.map { it.id })
        assertEquals(listOf(0, 1, 2, 3), result.map { it.sortOrder })
    }
}
