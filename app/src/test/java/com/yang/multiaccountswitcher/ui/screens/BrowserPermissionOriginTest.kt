package com.yang.multiaccountswitcher.ui.screens

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BrowserPermissionOriginTest {

    @Test
    fun isTrustedMediaOrigin_allowsHttpsAndHttpLocalhostOnly() {
        assertTrue(isTrustedMediaOrigin(Uri.parse("https://meet.google.com")))
        assertTrue(isTrustedMediaOrigin(Uri.parse("https://example.com:8443/call")))
        assertTrue(isTrustedMediaOrigin(Uri.parse("http://localhost:3000")))
        assertTrue(isTrustedMediaOrigin(Uri.parse("http://127.0.0.1:8080")))

        assertFalse(isTrustedMediaOrigin(null))
        assertFalse(isTrustedMediaOrigin(Uri.parse("http://example.com")))
        assertFalse(isTrustedMediaOrigin(Uri.parse("file://localhost/sdcard/index.html")))
        assertFalse(isTrustedMediaOrigin(Uri.parse("file:///sdcard/index.html")))
        assertFalse(isTrustedMediaOrigin(Uri.parse("javascript:alert(1)")))
        assertFalse(isTrustedMediaOrigin(Uri.parse("https://")))
    }

    @Test
    fun normalizeOriginKey_normalizesSchemeHostAndDefaultPorts() {
        assertEquals("https://meet.google.com", normalizeOriginKey(Uri.parse("HTTPS://Meet.Google.Com:443/abc")))
        assertEquals("https://meet.google.com:8443", normalizeOriginKey(Uri.parse("https://meet.google.com:8443/abc")))
        assertEquals("http://localhost", normalizeOriginKey(Uri.parse("http://LOCALHOST:80/test")))
        assertEquals("http://localhost:3000", normalizeOriginKey(Uri.parse("http://localhost:3000/test")))
        assertEquals("", normalizeOriginKey(null))
        assertEquals("", normalizeOriginKey(Uri.parse("file:///sdcard/test.html")))
    }
}
