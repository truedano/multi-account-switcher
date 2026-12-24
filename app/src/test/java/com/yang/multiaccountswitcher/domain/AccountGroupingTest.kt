package com.yang.multiaccountswitcher.domain

import com.yang.multiaccountswitcher.data.Account
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountGroupingTest {

    @Test
    fun detectServiceLabel_normalizesKnownPlatformsAndHosts() {
        assertEquals("Instagram", AccountGrouping.detectServiceLabel("https://www.instagram.com/user"))
        assertEquals("Threads", AccountGrouping.detectServiceLabel("https://www.threads.net/@demo"))
        assertEquals("Facebook", AccountGrouping.detectServiceLabel("https://m.facebook.com/page"))
        assertEquals("YouTube", AccountGrouping.detectServiceLabel("https://youtu.be/abc123"))
        assertEquals("X", AccountGrouping.detectServiceLabel("https://twitter.com/home"))
        assertEquals("muse.ai", AccountGrouping.detectServiceLabel("https://www.muse.ai/dashboard"))
        assertNull(AccountGrouping.detectServiceLabel(null))
        assertNull(AccountGrouping.detectServiceLabel("   "))
    }

    @Test
    fun buildSections_groupsByNatureAndByServiceWithUnassignedLast() {
        val accounts = listOf(
            Account(id = "acc_01", displayName = "IG Work", startUrl = "https://instagram.com", sortOrder = 0, group = "工作"),
            Account(id = "acc_02", displayName = "No Group", startUrl = null, sortOrder = 1, group = null),
            Account(id = "acc_03", displayName = "IG Personal", startUrl = "https://www.instagram.com/me", sortOrder = 2, group = "私人"),
            Account(id = "acc_04", displayName = "FB Work", startUrl = "https://facebook.com", sortOrder = 3, group = "工作"),
        )

        val byGroup = AccountGrouping.buildSections(accounts, globalStartUrl = null, mode = AccountGroupingMode.BY_GROUP)
        assertEquals(listOf("工作", "私人", null), byGroup.map { it.label })
        assertEquals(listOf("acc_01", "acc_04"), byGroup[0].accounts.map { it.id })
        assertEquals(listOf("acc_03"), byGroup[1].accounts.map { it.id })
        assertEquals(listOf("acc_02"), byGroup[2].accounts.map { it.id })

        val byService = AccountGrouping.buildSections(accounts, globalStartUrl = null, mode = AccountGroupingMode.BY_SERVICE)
        assertEquals(listOf("Facebook", "Instagram", null), byService.map { it.label })
        assertEquals(listOf("acc_04"), byService[0].accounts.map { it.id })
        assertEquals(listOf("acc_01", "acc_03"), byService[1].accounts.map { it.id })
        assertEquals(listOf("acc_02"), byService[2].accounts.map { it.id })
    }
}
