package com.yang.multiaccountswitcher.web

import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileIsolationTest {

    private lateinit var server: LocalTestServer
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = LocalTestServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun unsupportedMultiProfile_preventsCreation() {
        val manager = ProfileManager(supportChecker = { false })
        assertFalse(manager.isMultiProfileSupported())

        var threw = false
        try {
            runOnMainSync {
                WebViewFactory.create(context, "acc_01", manager)
            }
        } catch (_: UnsupportedOperationException) {
            threw = true
        }
        assertTrue("Expected UnsupportedOperationException when MULTI_PROFILE unsupported", threw)
    }

    @Test
    fun cookies_httpOnlyAndJs_areIsolatedAcrossProfiles() {
        val manager = ProfileManager()
        assertTrue("Device WebView must support MULTI_PROFILE", manager.isMultiProfileSupported())

        val webA = createWebView("iso_cookie_a", manager)
        val webB = createWebView("iso_cookie_b", manager)
        try {
            loadAndWait(webA, "${server.baseUrl}/set?val=VAL_A")
            loadAndWait(webB, "${server.baseUrl}/check")
            val bBefore = evalJs(webB, "window.getServerCookie()")
            assertFalse("Profile B must not see A's cookie: $bBefore", bBefore.contains("VAL_A"))

            loadAndWait(webB, "${server.baseUrl}/set?val=VAL_B")
            loadAndWait(webA, "${server.baseUrl}/check")
            loadAndWait(webB, "${server.baseUrl}/check")

            val aServer = evalJs(webA, "window.getServerCookie()")
            val aJs = evalJs(webA, "window.getJsCookie()")
            val bServer = evalJs(webB, "window.getServerCookie()")

            assertTrue("A HttpOnly missing: $aServer", aServer.contains("account_httponly=VAL_A"))
            assertTrue("A JS cookie missing: $aJs", aJs.contains("account_js=VAL_A"))
            assertFalse("A polluted by B: $aServer", aServer.contains("VAL_B"))
            assertTrue("B HttpOnly missing: $bServer", bServer.contains("account_httponly=VAL_B"))
            assertFalse("B polluted by A: $bServer", bServer.contains("VAL_A"))
        } finally {
            destroyWebView(webA)
            destroyWebView(webB)
        }
    }

    @Test
    fun localStorage_andIndexedDb_areIsolatedAcrossProfiles() {
        val manager = ProfileManager()
        val webA = createWebView("iso_store_a", manager)
        val webB = createWebView("iso_store_b", manager)
        try {
            loadAndWait(webA, "${server.baseUrl}/check")
            loadAndWait(webB, "${server.baseUrl}/check")

            evalJs(webA, "window.setLocal('LOCAL_A')")
            evalJs(webB, "window.setLocal('LOCAL_B')")
            assertEquals("LOCAL_A", evalJs(webA, "window.getLocal()"))
            assertEquals("LOCAL_B", evalJs(webB, "window.getLocal()"))

            evalJs(webA, "window.setIdb('IDB_A')")
            assertEquals("SAVED:IDB_A", awaitIdb(webA))
            evalJs(webB, "window.setIdb('IDB_B')")
            assertEquals("SAVED:IDB_B", awaitIdb(webB))

            evalJs(webA, "window.getIdb()")
            assertEquals("IDB_A", awaitIdb(webA))
            evalJs(webB, "window.getIdb()")
            assertEquals("IDB_B", awaitIdb(webB))
        } finally {
            destroyWebView(webA)
            destroyWebView(webB)
        }
    }

    @Test
    fun cookiePersistence_survivesWebViewDestroyAndRecreate() {
        val manager = ProfileManager()
        val web1 = createWebView("persist_acc_01", manager)
        loadAndWait(web1, "${server.baseUrl}/set?val=PERSIST_OK")
        runOnMainSync { manager.flushCookies("persist_acc_01") }
        destroyWebView(web1)

        val web2 = createWebView("persist_acc_01", manager)
        try {
            loadAndWait(web2, "${server.baseUrl}/check")
            val serverCookie = evalJs(web2, "window.getServerCookie()")
            assertTrue("Expected persisted HttpOnly cookie: $serverCookie", serverCookie.contains("account_httponly=PERSIST_OK"))
        } finally {
            destroyWebView(web2)
        }
    }

    @Test
    fun clearAccountData_removesTargetOnlyAndPreservesOthers() {
        val manager = ProfileManager()
        val webA = createWebView("clear_a", manager)
        val webB = createWebView("clear_b", manager)

        loadAndWait(webA, "${server.baseUrl}/set?val=CLEAR_A")
        evalJs(webA, "window.setLocal('LOCAL_CLEAR_A')")
        loadAndWait(webB, "${server.baseUrl}/set?val=KEEP_B")
        evalJs(webB, "window.setLocal('LOCAL_KEEP_B')")

        runBlocking {
            manager.clearAccountData("clear_a", webA)
        }

        val webAAfter = createWebView("clear_a", manager)
        try {
            loadAndWait(webAAfter, "${server.baseUrl}/check")
            loadAndWait(webB, "${server.baseUrl}/check")

            val aCookie = evalJs(webAAfter, "window.getServerCookie()")
            val aLocal = evalJs(webAAfter, "window.getLocal()")
            val bCookie = evalJs(webB, "window.getServerCookie()")
            val bLocal = evalJs(webB, "window.getLocal()")

            assertFalse("A cookie should be cleared: $aCookie", aCookie.contains("CLEAR_A"))
            assertEquals("", aLocal)
            assertTrue("B cookie must survive: $bCookie", bCookie.contains("account_httponly=KEEP_B"))
            assertEquals("LOCAL_KEEP_B", bLocal)
        } finally {
            destroyWebView(webAAfter)
            destroyWebView(webB)
        }
    }

    @Test
    fun tenProfiles_isolatedSimultaneously() {
        val manager = ProfileManager()
        val ids = (1..10).map { "ten_acc_%02d".format(it) }

        for ((idx, id) in ids.withIndex()) {
            val marker = "USER_${idx + 1}"
            val web = createWebView(id, manager)
            try {
                loadAndWait(web, "${server.baseUrl}/set?val=$marker")
                evalJs(web, "window.setLocal('L_$marker')")
                runOnMainSync { manager.flushCookies(id) }
            } finally {
                destroyWebView(web)
            }
        }

        for ((idx, id) in ids.withIndex()) {
            val expected = "USER_${idx + 1}"
            val web = createWebView(id, manager)
            try {
                loadAndWait(web, "${server.baseUrl}/check")
                val cookie = evalJs(web, "window.getServerCookie()")
                val local = evalJs(web, "window.getLocal()")
                assertTrue("Profile $id missing $expected: $cookie", cookie.contains("account_httponly=$expected"))
                assertEquals("L_$expected", local)
            } finally {
                destroyWebView(web)
            }
        }
    }

    private fun createWebView(accountId: String, manager: ProfileManager): WebView {
        val ref = AtomicReference<WebView>()
        runOnMainSync {
            ref.set(WebViewFactory.create(context, accountId, manager))
        }
        return ref.get()
    }

    private fun destroyWebView(webView: WebView) {
        runOnMainSync {
            webView.stopLoading()
            webView.destroy()
        }
    }

    private fun loadAndWait(webView: WebView, url: String) {
        val latch = CountDownLatch(1)
        runOnMainSync {
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    latch.countDown()
                }
            }
            webView.loadUrl(url)
        }
        assertTrue("Timed out loading $url", latch.await(15, TimeUnit.SECONDS))
    }

    private fun evalJs(webView: WebView, script: String): String {
        val ref = AtomicReference<String>("")
        val latch = CountDownLatch(1)
        runOnMainSync {
            webView.evaluateJavascript(script) { raw ->
                ref.set(decodeJsString(raw))
                latch.countDown()
            }
        }
        assertTrue("Timed out evaluating JS: $script", latch.await(10, TimeUnit.SECONDS))
        return ref.get()
    }

    private fun awaitIdb(webView: WebView): String {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val status = evalJs(webView, "window.idbResult")
            if (status != "PENDING") return status
            Thread.sleep(100)
        }
        throw AssertionError("IndexedDB operation timed out")
    }

    private fun decodeJsString(raw: String?): String {
        if (raw == null || raw == "null") return ""
        val trimmed = raw.trim()
        return if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\u003C", "<")
                .replace("\\u003E", ">")
        } else {
            trimmed
        }
    }

    private fun runOnMainSync(block: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    }
}
