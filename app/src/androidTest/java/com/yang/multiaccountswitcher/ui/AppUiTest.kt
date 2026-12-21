package com.yang.multiaccountswitcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AppSettings
import com.yang.multiaccountswitcher.domain.UrlPolicy
import com.yang.multiaccountswitcher.ui.screens.AccountListScreen
import com.yang.multiaccountswitcher.ui.screens.ClearAccountDialog
import com.yang.multiaccountswitcher.ui.screens.SettingsScreen
import com.yang.multiaccountswitcher.ui.screens.UnsupportedScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun tenAccounts(): List<Account> = (1..10).map { i ->
        Account(
            id = "acc_%02d".format(i),
            displayName = "帳號 $i",
            sortOrder = i - 1,
        )
    }

    @Test
    fun accountList_displaysAccountsAndMoreMenuActions() {
        var clearedId: String? = null
        var deletedId: String? = null
        var savedName: String? = null

        composeRule.setContent {
            MaterialTheme {
                AccountListScreen(
                    settings = AppSettings(
                        globalStartUrl = "https://example.com",
                        accounts = tenAccounts(),
                    ),
                    onOpenAccount = {},
                    onOpenSettings = {},
                    onEditAccount = { _, newName, _, _ ->
                        if (newName.isBlank()) "帳號名稱不可為空白"
                        else {
                            savedName = newName
                            null
                        }
                    },
                    onClearAccountData = { clearedId = it },
                    onDeleteAccount = { deletedId = it },
                )
            }
        }

        composeRule.onNodeWithTag("account_card_acc_01").assertIsDisplayed()
        composeRule.onNodeWithText("帳號 1").assertIsDisplayed()

        // More menu -> Edit -> validate blank -> save
        composeRule.onNodeWithContentDescription("更多操作 帳號 1").performClick()
        composeRule.onNodeWithText("編輯帳號").performClick()
        composeRule.onNodeWithText("帳號名稱").performTextClearance()
        composeRule.onNodeWithText("儲存").performClick()
        composeRule.onNodeWithText("帳號名稱不可為空白").assertIsDisplayed()

        composeRule.onNodeWithText("帳號名稱").performTextInput("主帳號")
        composeRule.onNodeWithText("儲存").performClick()
        assertEquals("主帳號", savedName)

        // More menu -> Clear login data
        composeRule.onNodeWithContentDescription("更多操作 帳號 1").performClick()
        composeRule.onNodeWithText("清除登入資料").performClick()
        composeRule.onNodeWithText("確定清除").performClick()
        assertEquals("acc_01", clearedId)

        // More menu -> Delete account slot
        composeRule.onNodeWithContentDescription("更多操作 帳號 1").performClick()
        composeRule.onNodeWithText("刪除帳號槽位").performClick()
        composeRule.onNodeWithText("確定刪除").performClick()
        assertEquals("acc_01", deletedId)
    }

    @Test
    fun settingsScreen_rejectsInvalidUrlAndSavesValidUrl() {
        var savedUrl: String? = null

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    currentGlobalStartUrl = null,
                    onBack = {},
                    onSaveGlobalStartUrl = { raw ->
                        val result = UrlPolicy.normalizeStartUrl(raw)
                        if (result.isFailure) {
                            result.exceptionOrNull()?.message
                        } else {
                            savedUrl = result.getOrNull()
                            null
                        }
                    },
                )
            }
        }

        composeRule.onNodeWithText("新增服務網址").performTextInput("javascript:alert(1)")
        composeRule.onNodeWithText(" 加入常用網址").performClick()
        composeRule.onNodeWithText("僅支援 http 或 https 網址").assertIsDisplayed()

        composeRule.onNodeWithText("新增服務網址").performTextClearance()
        composeRule.onNodeWithText("新增服務網址").performTextInput("example.com")
        composeRule.onNodeWithText(" 加入常用網址").performClick()
        assertEquals("https://example.com", savedUrl)
    }

    @Test
    fun clearAccountDialog_cancelAndConfirmBehaveCorrectly() {
        var confirmed = false
        var dismissed = false

        composeRule.setContent {
            MaterialTheme {
                ClearAccountDialog(
                    accountName = "帳號 1",
                    onDismiss = { dismissed = true },
                    onConfirm = { confirmed = true },
                )
            }
        }

        composeRule.onNodeWithText("取消").performClick()
        assertTrue(dismissed)
        assertFalse(confirmed)

        composeRule.onNodeWithText("確定清除").performClick()
        assertTrue(confirmed)
    }

    @Test
    fun unsupportedScreen_displaysExplicitWarning() {
        composeRule.setContent {
            MaterialTheme {
                UnsupportedScreen()
            }
        }

        composeRule.onNodeWithText("裝置尚未支援多帳號隔離").assertIsDisplayed()
    }
}
