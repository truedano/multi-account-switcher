package com.yang.multiaccountswitcher.web

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebViewCompat

object WebViewFactory {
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
            setSupportMultipleWindows(false)
            useWideViewPort = false
            loadWithOverviewMode = false
        }

        return webView
    }
}
