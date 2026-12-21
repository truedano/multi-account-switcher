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
import androidx.test.platform.app.InstrumentationRegistry
import com.yang.multiaccountswitcher.R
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

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun tenAccounts(): List<Account> = (1..10).map { i ->
        Account(
            id = "acc_%02d".format(i),
            displayName = context.getString(R.string.account_default_name, i),
            sortOrder = i - 1,
        )
    }

    @Test
    fun accountList_displaysAccountsAndMoreMenuActions() {
        var clearedId: String? = null
        var deletedId: String? = null
        var savedName: String? = null
        val firstName = context.getString(R.string.account_default_name, 1)
        val moreDesc = context.getString(R.string.account_more_actions_cd, firstName)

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
                        if (newName.isBlank()) UiText.Resource(R.string.error_account_name_blank)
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
        composeRule.onNodeWithText(firstName).assertIsDisplayed()

        // More menu -> Edit -> validate blank -> save
        composeRule.onNodeWithContentDescription(moreDesc).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_menu_edit)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_dialog_name_label)).performTextClearance()
        composeRule.onNodeWithText(context.getString(R.string.common_save)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.error_account_name_blank)).assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.account_dialog_name_label)).performTextInput("Primary")
        composeRule.onNodeWithText(context.getString(R.string.common_save)).performClick()
        assertEquals("Primary", savedName)

        // More menu -> Clear login data
        composeRule.onNodeWithContentDescription(moreDesc).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_menu_clear)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.clear_dialog_confirm)).performClick()
        assertEquals("acc_01", clearedId)

        // More menu -> Delete account slot
        composeRule.onNodeWithContentDescription(moreDesc).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_menu_delete)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.account_dialog_delete_confirm)).performClick()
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
                            UiText.Resource(R.string.error_url_invalid_scheme)
                        } else {
                            savedUrl = result.getOrNull()
                            null
                        }
                    },
                )
            }
        }

        val inputLabel = context.getString(R.string.settings_url_input_label)
        val addButton = context.getString(R.string.settings_add_url_button)
        composeRule.onNodeWithText(inputLabel).performTextInput("javascript:alert(1)")
        composeRule.onNodeWithText(addButton).performClick()
        composeRule.onNodeWithText(context.getString(R.string.error_url_invalid_scheme)).assertIsDisplayed()

        composeRule.onNodeWithText(inputLabel).performTextClearance()
        composeRule.onNodeWithText(inputLabel).performTextInput("example.com")
        composeRule.onNodeWithText(addButton).performClick()
        assertEquals("https://example.com", savedUrl)
    }

    @Test
    fun clearAccountDialog_cancelAndConfirmBehaveCorrectly() {
        var confirmed = false
        var dismissed = false

        composeRule.setContent {
            MaterialTheme {
                ClearAccountDialog(
                    accountName = context.getString(R.string.account_default_name, 1),
                    onDismiss = { dismissed = true },
                    onConfirm = { confirmed = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.common_cancel)).performClick()
        assertTrue(dismissed)
        assertFalse(confirmed)

        composeRule.onNodeWithText(context.getString(R.string.clear_dialog_confirm)).performClick()
        assertTrue(confirmed)
    }

    @Test
    fun unsupportedScreen_displaysExplicitWarning() {
        composeRule.setContent {
            MaterialTheme {
                UnsupportedScreen()
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.unsupported_title)).assertIsDisplayed()
    }
}
