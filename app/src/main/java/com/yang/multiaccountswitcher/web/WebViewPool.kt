package com.yang.multiaccountswitcher.web

import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient

class LruEvictionTracker(private var maxSize: Int) {
    init {
        require(maxSize >= 1) { "maxSize 必須大於等於 1" }
    }

    private val order = LinkedHashMap<String, Unit>(maxSize, 0.75f, true)

    fun setMaxSize(newMaxSize: Int): List<String> {
        require(newMaxSize >= 1) { "maxSize 必須大於等於 1" }
        maxSize = newMaxSize
        val evicted = mutableListOf<String>()
        while (order.size > maxSize) {
            val eldestKey = order.entries.first().key
            order.remove(eldestKey)
            evicted.add(eldestKey)
        }
        return evicted
    }

    fun touch(key: String): String? {
        order[key] = Unit
        if (order.size <= maxSize) return null
        val eldestKey = order.entries.first().key
        order.remove(eldestKey)
        return eldestKey
    }

    fun remove(key: String) {
        order.remove(key)
    }

    fun evictAllExcept(keepKey: String?): List<String> {
        val toEvict = order.keys.filter { it != keepKey }
        toEvict.forEach { order.remove(it) }
        return toEvict
    }

    fun keysInOrder(): List<String> = order.keys.toList()
}

class WebViewPool(
    private val profileManager: ProfileManager,
    maxSize: Int = DEFAULT_MAX_SIZE,
) {
    private val tracker = LruEvictionTracker(maxSize)
    private val views = mutableMapOf<String, WebView>()

    fun cachedIds(): Set<String> = views.keys.toSet()

    fun get(accountId: String): WebView? {
        val webView = views[accountId] ?: return null
        tracker.touch(accountId)
        webView.onResume()
        return webView
    }

    fun put(accountId: String, webView: WebView) {
        val existing = views[accountId]
        if (existing != null && existing !== webView) {
            destroySafely(accountId, existing)
        }
        views[accountId] = webView
        val evictedId = tracker.touch(accountId)
        if (evictedId != null && evictedId != accountId) {
            views.remove(evictedId)?.let { evictedView ->
                destroySafely(evictedId, evictedView)
            }
        }
    }

    fun pause(accountId: String) {
        val webView = views[accountId] ?: return
        profileManager.flushCookies(accountId)
        webView.onPause()
    }

    fun detach(accountId: String) {
        val webView = views[accountId] ?: return
        (webView.parent as? ViewGroup)?.removeView(webView)
    }

    fun remove(accountId: String): WebView? {
        tracker.remove(accountId)
        val webView = views.remove(accountId) ?: return null
        (webView.parent as? ViewGroup)?.removeView(webView)
        return webView
    }

    fun trimBackground(activeAccountId: String?) {
        val evictedIds = tracker.evictAllExcept(activeAccountId)
        evictedIds.forEach { id ->
            views.remove(id)?.let { destroySafely(id, it) }
        }
    }

    fun updateMaxSize(newMaxSize: Int, activeAccountId: String? = null) {
        val evictedIds = tracker.setMaxSize(newMaxSize)
        evictedIds.forEach { id ->
            if (id != activeAccountId) {
                views.remove(id)?.let { destroySafely(id, it) }
            }
        }
    }

    fun clearAll() {
        val snapshot = views.toMap()
        views.clear()
        tracker.evictAllExcept(null)
        snapshot.forEach { (id, webView) ->
            destroySafely(id, webView)
        }
    }

    private fun destroySafely(accountId: String, webView: WebView) {
        profileManager.flushCookies(accountId)
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    companion object {
        const val DEFAULT_MAX_SIZE = 3
    }
}
