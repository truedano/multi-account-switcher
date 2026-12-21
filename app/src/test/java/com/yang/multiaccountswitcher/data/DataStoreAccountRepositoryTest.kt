package com.yang.multiaccountswitcher.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yang.multiaccountswitcher.domain.ProfileNameMapper
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DataStoreAccountRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createRepo(file: File, scope: CoroutineScope): DataStoreAccountRepository {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        return DataStoreAccountRepository(dataStore)
    }

    @Test
    fun initializeIfNeeded_createsTenDefaultAccounts() = runTest {
        val file = tempFolder.newFile("prefs_init.preferences_pb")
        val scope = CoroutineScope(SupervisorJob())
        try {
            val repo = createRepo(file, scope)
            repo.initializeIfNeeded()

            val settings = repo.settings.first()
            assertEquals(10, settings.accounts.size)
            assertEquals((1..10).map { "Account $it" }, settings.accounts.map { it.displayName })
            assertEquals((1..10).map { "acc_%02d".format(it) }, settings.accounts.map { it.id })
            assertEquals((0..9).toList(), settings.accounts.map { it.sortOrder })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun renameAccount_keepsIdAndProfileName_andRejectsBlank() = runTest {
        val file = tempFolder.newFile("prefs_rename.preferences_pb")
        val scope = CoroutineScope(SupervisorJob())
        try {
            val repo = createRepo(file, scope)
            repo.initializeIfNeeded()
            val original = repo.settings.first().accounts.first()
            val originalProfile = ProfileNameMapper.toProfileName(original.id)

            val blankResult = repo.renameAccount(original.id, "   ")
            assertTrue(blankResult.isFailure)

            val okResult = repo.renameAccount(original.id, "  工作主帳  ")
            assertTrue(okResult.isSuccess)

            val updated = repo.settings.first().accounts.first { it.id == original.id }
            assertEquals(original.id, updated.id)
            assertEquals("工作主帳", updated.displayName)
            assertEquals(originalProfile, ProfileNameMapper.toProfileName(updated.id))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun startUrl_normalizesAndResetsMatchingLastUrls() = runTest {
        val file = tempFolder.newFile("prefs_url.preferences_pb")
        val scope = CoroutineScope(SupervisorJob())
        try {
            val repo = createRepo(file, scope)
            repo.initializeIfNeeded()

            // Set override on acc_02 only
            val overrideResult = repo.updateAccountStartUrl("acc_02", "custom.example.org/login")
            assertTrue(overrideResult.isSuccess)
            assertEquals("https://custom.example.org/login", overrideResult.getOrNull())

            repo.updateLastUrl("acc_01", "https://old.example.com/home")
            repo.updateLastUrl("acc_02", "https://custom.example.org/inbox")

            // Update global start URL: acc_01 lastUrl resets, acc_02 lastUrl stays
            val globalResult = repo.updateGlobalStartUrl("example.com")
            assertTrue(globalResult.isSuccess)
            assertEquals("https://example.com", globalResult.getOrNull())

            val afterGlobal = repo.settings.first()
            val acc1 = afterGlobal.accounts.first { it.id == "acc_01" }
            val acc2 = afterGlobal.accounts.first { it.id == "acc_02" }
            assertNull(acc1.lastUrl)
            assertEquals("https://custom.example.org/inbox", acc2.lastUrl)
            assertEquals("https://example.com", repo.effectiveStartUrl(afterGlobal, acc1))
            assertEquals("https://custom.example.org/login", repo.effectiveStartUrl(afterGlobal, acc2))

            // Invalid URLs rejected
            assertTrue(repo.updateGlobalStartUrl("   ").isFailure)
            assertTrue(repo.updateGlobalStartUrl("javascript:alert(1)").isFailure)
            assertTrue(repo.updateGlobalStartUrl("file:///etc/passwd").isFailure)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun reorderAndLastUrl_persistAcrossRepositoryRestart() = runTest {
        val file = tempFolder.newFile("prefs_restart.preferences_pb")

        val scope1 = CoroutineScope(SupervisorJob())
        try {
            val repo1 = createRepo(file, scope1)
            repo1.initializeIfNeeded()
            repo1.renameAccount("acc_03", "第三帳")
            repo1.moveAccountUp("acc_03")
            repo1.updateLastUrl("acc_03", "https://example.com/dashboard")
        } finally {
            scope1.cancel()
        }

        // Wait a tiny bit / new scope simulating process restart
        val scope2 = CoroutineScope(SupervisorJob())
        try {
            val repo2 = createRepo(file, scope2)
            val settings = repo2.settings.first()
            assertEquals("acc_03", settings.accounts[1].id)
            assertEquals("第三帳", settings.accounts[1].displayName)
            assertEquals("https://example.com/dashboard", settings.accounts[1].lastUrl)
            assertNotNull(settings.accounts[1].sortOrder)
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun addAndDeleteAccount_generatesUniqueIdsAndNormalizesOrder() = runTest {
        val file = tempFolder.newFile("prefs_add_delete.preferences_pb")
        val scope = CoroutineScope(SupervisorJob())
        try {
            val repo = createRepo(file, scope)
            repo.initializeIfNeeded()

            val added1 = repo.addAccount(name = "備用 11", rawStartUrl = "example.com/11").getOrThrow()
            assertEquals("acc_11", added1.id)
            assertEquals("備用 11", added1.displayName)
            assertEquals("https://example.com/11", added1.startUrl)
            assertEquals(11, repo.settings.first().accounts.size)

            assertTrue(repo.deleteAccount("acc_11").isSuccess)
            assertEquals(10, repo.settings.first().accounts.size)

            // Deleting acc_11 and adding again must not reuse acc_11
            val added2 = repo.addAccount(name = null, rawStartUrl = null).getOrThrow()
            assertEquals("acc_12", added2.id)
            assertEquals("Account 12", added2.displayName)
            assertEquals((0..10).toList(), repo.settings.first().accounts.map { it.sortOrder })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun savedStartUrls_supportsMultipleAddDedupDefaultSwitchAndRemove() = runTest {
        val file = tempFolder.newFile("prefs_saved_urls.preferences_pb")
        val scope = CoroutineScope(SupervisorJob())
        try {
            val repo = createRepo(file, scope)
            repo.initializeIfNeeded()

            assertTrue(repo.addSavedStartUrl("muse.ai").isSuccess)
            assertTrue(repo.addSavedStartUrl("example.com").isSuccess)
            // Duplicate ignored
            assertTrue(repo.addSavedStartUrl("https://muse.ai").isSuccess)

            val afterAdd = repo.settings.first()
            assertEquals("https://muse.ai", afterAdd.globalStartUrl)
            assertEquals(listOf("https://muse.ai", "https://example.com"), afterAdd.savedStartUrls)

            // Switch default
            assertTrue(repo.updateGlobalStartUrl("https://example.com").isSuccess)
            assertEquals("https://example.com", repo.settings.first().globalStartUrl)

            // Remove current default falls back to remaining saved URL
            repo.removeSavedStartUrl("https://example.com")
            val afterRemove = repo.settings.first()
            assertEquals("https://muse.ai", afterRemove.globalStartUrl)
            assertEquals(listOf("https://muse.ai"), afterRemove.savedStartUrls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun accountGroup_persistsUpdatesAndClearsProperly() = runTest {
        val file = tempFolder.newFile("prefs_groups.preferences_pb")
        val scope = CoroutineScope(SupervisorJob())
        try {
            val repo = createRepo(file, scope)
            repo.initializeIfNeeded()

            assertTrue(repo.updateAccountGroup("acc_01", "  工作  ").isSuccess)
            val created = repo.addAccount(name = "生活備用", rawStartUrl = null, group = "生活").getOrThrow()

            val settings = repo.settings.first()
            assertEquals("工作", settings.accounts.first { it.id == "acc_01" }.group)
            assertEquals("生活", settings.accounts.first { it.id == created.id }.group)
            assertNull(settings.accounts.first { it.id == "acc_02" }.group)

            assertTrue(repo.updateAccountGroup("acc_01", "   ").isSuccess)
            assertNull(repo.settings.first().accounts.first { it.id == "acc_01" }.group)
        } finally {
            scope.cancel()
        }
    }
}
