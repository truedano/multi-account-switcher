package com.yang.multiaccountswitcher.web

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

object WebViewFactory {
    val BLOB_INTERCEPTOR_SCRIPT: String = """
        (function() {
          if (window.__masBlobHookInstalled) return;
          window.__masBlobHookInstalled = true;
          var blobCache = new Map();
          var nameCache = new Map();
          var timers = new Map();
          window.__masBlobCache = blobCache;
          window.__masBlobNames = nameCache;

          var origCreate = URL.createObjectURL;
          var origRevoke = URL.revokeObjectURL;

          function scheduleCleanup(url, delayMs, shouldRevoke) {
            var prev = timers.get(url);
            if (prev) clearTimeout(prev);
            var t = setTimeout(function() {
              timers.delete(url);
              blobCache.delete(url);
              nameCache.delete(url);
              if (shouldRevoke && typeof origRevoke === 'function') {
                try { origRevoke.call(URL, url); } catch (_) {}
              }
            }, delayMs);
            timers.set(url, t);
          }

          if (typeof origCreate === 'function') {
            URL.createObjectURL = function(obj) {
              var url = origCreate.call(URL, obj);
              if (obj && typeof Blob !== 'undefined' && obj instanceof Blob) {
                blobCache.set(url, obj);
                scheduleCleanup(url, 120000, false);
              }
              return url;
            };
          }

          if (typeof origRevoke === 'function') {
            URL.revokeObjectURL = function(url) {
              if (blobCache.has(url)) {
                scheduleCleanup(url, 30000, true);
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
