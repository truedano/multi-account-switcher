package com.yang.multiaccountswitcher.web

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

object WebViewFactory {
    private const val MAX_BLOB_CACHE_ENTRIES = 16
    private const val MAX_BLOB_CACHE_TOTAL_BYTES = 256L * 1024L * 1024L
    private const val BLOB_CACHE_TTL_MS = 120_000L
    private const val BLOB_REVOKED_TTL_MS = 30_000L

    val BLOB_INTERCEPTOR_SCRIPT: String = """
        (function() {
          if (window.top !== window.self) return;
          if (window.__masBlobHookInstalled) return;
          window.__masBlobHookInstalled = true;
          var MAX_ENTRIES = $MAX_BLOB_CACHE_ENTRIES;
          var MAX_ENTRY_BYTES = ${DownloadHelper.MAX_BLOB_STREAM_BYTES};
          var MAX_TOTAL_BYTES = $MAX_BLOB_CACHE_TOTAL_BYTES;
          var CACHE_TTL_MS = $BLOB_CACHE_TTL_MS;
          var REVOKED_TTL_MS = $BLOB_REVOKED_TTL_MS;
          var blobCache = new Map();
          var nameCache = new Map();
          var timers = new Map();
          var pendingRevoke = new Set();
          var totalBytes = 0;
          window.__masBlobCache = blobCache;
          window.__masBlobNames = nameCache;

          var origCreate = URL.createObjectURL;
          var origRevoke = URL.revokeObjectURL;

          function deleteEntry(url, forceRevoke) {
            var prev = timers.get(url);
            if (prev) {
              clearTimeout(prev);
              timers.delete(url);
            }
            var existing = blobCache.get(url);
            if (existing) {
              totalBytes = Math.max(0, totalBytes - (existing.size || 0));
              blobCache.delete(url);
            }
            nameCache.delete(url);
            var shouldRevoke = forceRevoke || pendingRevoke.has(url);
            pendingRevoke.delete(url);
            if (shouldRevoke && typeof origRevoke === 'function') {
              try { origRevoke.call(URL, url); } catch (_) {}
            }
          }

          function scheduleCleanup(url, delayMs, shouldRevoke) {
            var prev = timers.get(url);
            if (prev) clearTimeout(prev);
            if (shouldRevoke) pendingRevoke.add(url);
            var t = setTimeout(function() {
              deleteEntry(url, false);
            }, delayMs);
            timers.set(url, t);
          }

          function evictIfNeeded() {
            while (blobCache.size > MAX_ENTRIES || totalBytes > MAX_TOTAL_BYTES) {
              var oldestKey = blobCache.keys().next().value;
              if (!oldestKey) break;
              deleteEntry(oldestKey, false);
            }
          }

          if (typeof origCreate === 'function') {
            URL.createObjectURL = function(obj) {
              var url = origCreate.call(URL, obj);
              if (obj && typeof Blob !== 'undefined' && obj instanceof Blob) {
                var size = obj.size || 0;
                if (size <= MAX_ENTRY_BYTES) {
                  deleteEntry(url, false);
                  blobCache.set(url, obj);
                  totalBytes += size;
                  evictIfNeeded();
                  scheduleCleanup(url, CACHE_TTL_MS, false);
                }
              }
              return url;
            };
          }

          if (typeof origRevoke === 'function') {
            URL.revokeObjectURL = function(url) {
              if (blobCache.has(url)) {
                scheduleCleanup(url, REVOKED_TTL_MS, true);
                return;
              }
              return origRevoke.call(URL, url);
            };
          }

          var origClick = HTMLAnchorElement.prototype.click;
          if (typeof origClick === 'function') {
            HTMLAnchorElement.prototype.click = function() {
              try {
                if (this.href && this.href.indexOf('blob:') === 0 && this.download) {
                  nameCache.set(this.href, this.download);
                }
              } catch (_) {}
              return origClick.apply(this, arguments);
            };
          }
          document.addEventListener('click', function(e) {
            try {
              var a = e.target && e.target.closest ? e.target.closest('a[href^="blob:"]') : null;
              if (a && a.download) {
                nameCache.set(a.href, a.download);
              }
            } catch (_) {}
          }, true);
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        accountId: String,
        profileManager: ProfileManager,
    ): WebView {
        profileManager.requireSupported()
        val profileName = profileManager.profileNameFor(accountId)
        val profile = profileManager.getOrCreateProfile(accountId)

        val webView = WebView(context)
        // Must be called immediately after creation, before any settings/JS/loadUrl/getProfile call.
        WebViewCompat.setProfile(webView, profileName)

        profile.cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(true)
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = 100
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, BLOB_INTERCEPTOR_SCRIPT, setOf("*"))
        }

        return webView
    }
}
