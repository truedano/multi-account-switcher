package com.yang.multiaccountswitcher.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LruEvictionTrackerTest {

    @Test
    fun putBeyondMaxSize_evictsLeastRecentlyUsed() {
        val tracker = LruEvictionTracker(maxSize = 3)
        assertNull(tracker.touch("acc_01"))
        assertNull(tracker.touch("acc_02"))
        assertNull(tracker.touch("acc_03"))

        // Access acc_01 so acc_02 becomes least recently used
        assertNull(tracker.touch("acc_01"))

        val evicted = tracker.touch("acc_04")
        assertEquals("acc_02", evicted)
        assertEquals(listOf("acc_03", "acc_01", "acc_04"), tracker.keysInOrder())
    }

    @Test
    fun remove_freesSlotWithoutEvictingOthers() {
        val tracker = LruEvictionTracker(maxSize = 3)
        tracker.touch("acc_01")
        tracker.touch("acc_02")
        tracker.touch("acc_03")

        tracker.remove("acc_02")
        assertNull(tracker.touch("acc_04"))
        assertEquals(listOf("acc_01", "acc_03", "acc_04"), tracker.keysInOrder())
    }

    @Test
    fun evictAllExcept_keepsOnlyActiveKey() {
        val tracker = LruEvictionTracker(maxSize = 3)
        tracker.touch("acc_01")
        tracker.touch("acc_02")
        tracker.touch("acc_03")

        val evicted = tracker.evictAllExcept("acc_02")
        assertEquals(listOf("acc_01", "acc_03"), evicted)
        assertEquals(listOf("acc_02"), tracker.keysInOrder())
    }
}
