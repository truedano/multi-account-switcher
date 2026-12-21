package com.yang.multiaccountswitcher

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun appDisplayName_isMultiAccountSwitcher() {
        assertEquals("Multi-Account Switcher", AppInfo.DISPLAY_NAME)
    }
}
