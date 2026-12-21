package com.yang.multiaccountswitcher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileNameMapperTest {

    @Test
    fun tenDefaultAccountIds_mapToTenUniqueValidNonDefaultNames() {
        val ids = (1..10).map { "acc_%02d".format(it) }
        val profileNames = ids.map { ProfileNameMapper.toProfileName(it) }

        assertEquals(10, profileNames.toSet().size)
        val validRegex = Regex("^[a-z0-9_]+$")
        profileNames.forEach { name ->
            assertTrue("Invalid profile name: $name", validRegex.matches(name))
            assertNotEquals("default", name.lowercase())
        }
    }

    @Test
    fun sameId_alwaysMapsToSameProfileName() {
        val first = ProfileNameMapper.toProfileName("acc_03")
        val second = ProfileNameMapper.toProfileName("acc_03")
        assertEquals(first, second)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankId_throwsIllegalArgumentException() {
        ProfileNameMapper.toProfileName("   ")
    }

    @Test
    fun defaultKeywordId_neverMapsToReservedDefaultName() {
        val mapped = ProfileNameMapper.toProfileName("Default")
        assertNotEquals("default", mapped.lowercase())
        assertTrue(Regex("^[a-z0-9_]+$").matches(mapped))
    }

    @Test
    fun idsDifferingOnlyByPunctuation_mapToDifferentNames() {
        val a = ProfileNameMapper.toProfileName("user-a")
        val b = ProfileNameMapper.toProfileName("user_a")
        assertNotEquals(a, b)
    }
}
