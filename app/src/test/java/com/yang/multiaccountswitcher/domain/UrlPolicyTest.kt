package com.yang.multiaccountswitcher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlPolicyTest {

    @Test
    fun httpAndHttps_openInApp() {
        assertEquals(
            UrlAction.OpenInApp("https://example.com/path?a=1"),
            UrlPolicy.classify("https://example.com/path?a=1"),
        )
        assertEquals(
            UrlAction.OpenInApp("http://127.0.0.1:8080/check"),
            UrlPolicy.classify("http://127.0.0.1:8080/check"),
        )
    }

    @Test
    fun externalSchemes_openExternalOrIntentUri() {
        assertEquals(
            UrlAction.OpenExternal("tel:0912345678"),
            UrlPolicy.classify("tel:0912345678"),
        )
        assertEquals(
            UrlAction.OpenExternal("mailto:test@example.com"),
            UrlPolicy.classify("mailto:test@example.com"),
        )
        assertEquals(
            UrlAction.OpenExternal("sms:0912345678"),
            UrlPolicy.classify("sms:0912345678"),
        )
        assertEquals(
            UrlAction.OpenIntentUri("intent://example.com/#Intent;scheme=https;end"),
            UrlPolicy.classify("intent://example.com/#Intent;scheme=https;end"),
        )
    }

    @Test
    fun dangerousAndInvalidUrls_areBlocked() {
        assertTrue(UrlPolicy.classify("") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("   ") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("/relative/path") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("javascript:alert(1)") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("data:text/html,<h1>hi</h1>") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("file:///etc/passwd") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("content://com.example/secret") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("blob:file:///etc/passwd") is UrlAction.Block)
        assertTrue(UrlPolicy.classify("blob:null/abc") is UrlAction.Block)
    }

    @Test
    fun blobWithHttpOrigin_opensInAppButIsNotPersistable() {
        val blobHttps = "blob:https://muse.ai/550e8400-e29b-41d4-a716-446655440000"
        val blobHttp = "blob:http://127.0.0.1:8080/1234"
        assertEquals(UrlAction.OpenInApp(blobHttps), UrlPolicy.classify(blobHttps))
        assertEquals(UrlAction.OpenInApp(blobHttp), UrlPolicy.classify(blobHttp))
        assertFalse(UrlPolicy.isPersistableLastUrl(blobHttps))
    }

    @Test
    fun aboutBlankAndSrcdoc_openInAppButOtherAboutBlocked() {
        assertEquals(UrlAction.OpenInApp("about:blank"), UrlPolicy.classify("about:blank"))
        assertEquals(UrlAction.OpenInApp("about:srcdoc"), UrlPolicy.classify("about:srcdoc"))
        assertFalse(UrlPolicy.isPersistableLastUrl("about:blank"))
        assertFalse(UrlPolicy.isPersistableLastUrl("about:srcdoc"))
        assertTrue(UrlPolicy.classify("about:config") is UrlAction.Block)
    }

    @Test
    fun isPersistableLastUrl_acceptsOnlyHttpHttpsWithHost() {
        assertTrue(UrlPolicy.isPersistableLastUrl("https://example.com/dashboard"))
        assertTrue(UrlPolicy.isPersistableLastUrl("http://localhost:3000"))
        assertFalse(UrlPolicy.isPersistableLastUrl(null))
        assertFalse(UrlPolicy.isPersistableLastUrl(""))
        assertFalse(UrlPolicy.isPersistableLastUrl("about:blank"))
        assertFalse(UrlPolicy.isPersistableLastUrl("javascript:void(0)"))
        assertFalse(UrlPolicy.isPersistableLastUrl("tel:123"))
    }

    @Test
    fun extractFallbackUrl_returnsDecodedHttpUrlOnly() {
        val intentUri =
            "intent://open#Intent;scheme=myapp;S.browser_fallback_url=https%3A%2F%2Fexample.com%2Ffallback;end"
        assertEquals("https://example.com/fallback", UrlPolicy.extractFallbackUrl(intentUri))

        val badFallback =
            "intent://open#Intent;scheme=myapp;S.browser_fallback_url=javascript%3Aalert(1);end"
        assertNull(UrlPolicy.extractFallbackUrl(badFallback))

        assertNull(UrlPolicy.extractFallbackUrl("intent://open#Intent;scheme=myapp;end"))
    }

    @Test
    fun guessDownloadFilename_prefersContentDispositionAndSanitizes() {
        assertEquals(
            "report.pdf",
            UrlPolicy.guessDownloadFilename(
                url = "https://example.com/download?id=1",
                contentDisposition = "attachment; filename=\"../report.pdf\"",
                mimeType = "application/pdf",
            ),
        )
        assertEquals(
            "帳單.pdf",
            UrlPolicy.guessDownloadFilename(
                url = "https://example.com/download?id=2",
                contentDisposition = "attachment; filename*=UTF-8''%E5%B8%B3%E5%96%AE.pdf",
                mimeType = "application/pdf",
            ),
        )
        assertEquals(
            "invoice.csv",
            UrlPolicy.guessDownloadFilename(
                url = "https://example.com/files/invoice.csv?token=abc",
                contentDisposition = null,
                mimeType = "text/csv",
            ),
        )
        assertEquals(
            "download",
            UrlPolicy.guessDownloadFilename(
                url = "https://example.com/",
                contentDisposition = null,
                mimeType = null,
            ),
        )
    }

    @Test
    fun guessDownloadFilename_appendsExtensionFromMimeTypeWhenMissing() {
        assertEquals(
            "download.pdf",
            UrlPolicy.guessDownloadFilename(
                url = "data:application/pdf;base64,JVBERi0xLjQK",
                contentDisposition = null,
                mimeType = "application/pdf",
            ),
        )
        assertEquals(
            "550e8400-e29b-41d4-a716-446655440000.png",
            UrlPolicy.guessDownloadFilename(
                url = "blob:https://example.com/550e8400-e29b-41d4-a716-446655440000",
                contentDisposition = null,
                mimeType = "image/png",
            ),
        )
        assertEquals(
            "export.csv",
            UrlPolicy.guessDownloadFilename(
                url = "https://example.com/api/export?id=99",
                contentDisposition = null,
                mimeType = "text/csv; charset=utf-8",
            ),
        )
        assertEquals(
            "download",
            UrlPolicy.guessDownloadFilename(
                url = "data:application/octet-stream;base64,AA==",
                contentDisposition = null,
                mimeType = "application/octet-stream",
            ),
        )
        assertEquals(
            "report.pdf",
            UrlPolicy.guessDownloadFilename(
                url = "https://example.com/report.pdf",
                contentDisposition = null,
                mimeType = "application/pdf",
            ),
        )
    }
}
