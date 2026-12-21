package com.yang.multiaccountswitcher

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun appDisplayName_isMultiAccountSwitcher() {
        assertEquals("多帳號切換", AppInfo.DISPLAY_NAME)
    }
}
