package com.yang.multiaccountswitcher.domain

import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountBackupCodecTest {

    @Test
    fun encodeAndDecode_roundTripsSettingsWithoutLastUrl() {
        val settings = AppSettings(
            globalStartUrl = "https://example.com",
            savedStartUrls = listOf("https://example.com", "https://muse.ai"),
            accounts = listOf(
                Account(
                    id = "acc_02",
                    displayName = "工作",
                    startUrl = "https://muse.ai",
                    lastUrl = "https://muse.ai/private?token=secret",
                    sortOrder = 1,
                    group = "Work",
                    note = "主工作信箱",
                ),
                Account(
                    id = "acc_01",
                    displayName = "個人",
                    startUrl = null,
                    lastUrl = "https://example.com/inbox",
                    sortOrder = 0,
                    group = null,
                ),
            ),
        )

        val json = AccountBackupCodec.encode(settings)
        assertFalse(json.contains("lastUrl"))
        assertFalse(json.contains("token=secret"))

        val decoded = AccountBackupCodec.decode("\uFEFF$json").getOrThrow()
        assertEquals("https://example.com", decoded.globalStartUrl)
        assertEquals(listOf("https://example.com", "https://muse.ai"), decoded.savedStartUrls)
        assertEquals(2, decoded.accounts.size)
        assertEquals("個人", decoded.accounts[0].displayName)
        assertNull(decoded.accounts[0].startUrl)
        assertNull(decoded.accounts[0].group)
        assertEquals("工作", decoded.accounts[1].displayName)
        assertEquals("https://muse.ai", decoded.accounts[1].startUrl)
        assertEquals("Work", decoded.accounts[1].group)
        assertEquals("主工作信箱", decoded.accounts[1].note)
    }

    @Test
    fun decode_filtersUnsafeUrlsAndRejectsInvalidPayloads() {
        val badJson = AccountBackupCodec.decode("{not-json")
        assertEquals(
            BackupDecodeError.InvalidJson,
            (badJson.exceptionOrNull() as InvalidBackupException).error,
        )

        val wrongFormat = AccountBackupCodec.decode(
            JSONObject().put("format", "other").put("version", 1).toString(),
        )
        assertEquals(
            BackupDecodeError.UnsupportedFormat,
            (wrongFormat.exceptionOrNull() as InvalidBackupException).error,
        )

        val wrongVersion = AccountBackupCodec.decode(
            JSONObject()
                .put("format", AccountBackupCodec.FORMAT_ID)
                .put("version", 99)
                .toString(),
        )
        assertEquals(
            BackupDecodeError.UnsupportedVersion,
            (wrongVersion.exceptionOrNull() as InvalidBackupException).error,
        )

        val withUnsafeUrls = JSONObject()
            .put("format", AccountBackupCodec.FORMAT_ID)
            .put("version", 1)
            .put("globalStartUrl", "javascript:alert(1)")
            .put(
                "savedStartUrls",
                JSONArray().put("file:///etc/passwd").put("https://safe.example.com"),
            )
            .put(
                "accounts",
                JSONArray().put(
                    JSONObject()
                        .put("displayName", "Safe")
                        .put("startUrl", "javascript:void(0)"),
                ),
            )
            .toString()

        val decoded = AccountBackupCodec.decode(withUnsafeUrls).getOrThrow()
        assertEquals("https://safe.example.com", decoded.globalStartUrl)
        assertEquals(listOf("https://safe.example.com"), decoded.savedStartUrls)
        assertNull(decoded.accounts.single().startUrl)
    }

    @Test
    fun decode_rejectsTooManyAccountsAndEmptyBackup() {
        val tooMany = JSONArray()
        repeat(AccountBackupCodec.MAX_ACCOUNTS + 1) { index ->
            tooMany.put(JSONObject().put("displayName", "Acc $index"))
        }
        val tooManyResult = AccountBackupCodec.decode(
            JSONObject()
                .put("format", AccountBackupCodec.FORMAT_ID)
                .put("version", 1)
                .put("accounts", tooMany)
                .toString(),
        )
        assertTrue(tooManyResult.isFailure)
        assertEquals(
            BackupDecodeError.TooManyAccounts,
            (tooManyResult.exceptionOrNull() as InvalidBackupException).error,
        )

        val emptyResult = AccountBackupCodec.decode(
            JSONObject()
                .put("format", AccountBackupCodec.FORMAT_ID)
                .put("version", 1)
                .put("accounts", JSONArray())
                .put("savedStartUrls", JSONArray())
                .toString(),
        )
        assertEquals(
            BackupDecodeError.EmptyBackup,
            (emptyResult.exceptionOrNull() as InvalidBackupException).error,
        )
    }
}
