package com.yang.multiaccountswitcher.web

import android.webkit.WebView
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.yang.multiaccountswitcher.domain.ProfileNameMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class ClearProfileResult(
    val cookiesCleared: Boolean,
    val profileDeleted: Boolean,
)

class ProfileManager(
    private val supportChecker: () -> Boolean = {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    },
) {
    fun isMultiProfileSupported(): Boolean = supportChecker()

    fun requireSupported() {
        if (!isMultiProfileSupported()) {
            throw UnsupportedOperationException(
                "Android System WebView on this device does not support Multi-Profile isolation. Please update Android System WebView from Google Play.",
            )
        }
    }

    fun profileNameFor(accountId: String): String = ProfileNameMapper.toProfileName(accountId)

    fun getOrCreateProfile(accountId: String): Profile {
        requireSupported()
        val profileName = profileNameFor(accountId)
        return ProfileStore.getInstance().getOrCreateProfile(profileName)
    }

    fun flushCookies(accountId: String) {
        if (!isMultiProfileSupported()) return
        val profileName = profileNameFor(accountId)
        val store = ProfileStore.getInstance()
        val profile = store.getProfile(profileName) ?: return
        profile.cookieManager.flush()
    }

    suspend fun clearAccountData(
        accountId: String,
        activeWebView: WebView? = null,
    ): ClearProfileResult = withContext(Dispatchers.Main) {
        requireSupported()
        val profileName = profileNameFor(accountId)

        if (activeWebView != null) {
            activeWebView.stopLoading()
            activeWebView.clearCache(true)
            activeWebView.clearHistory()
            activeWebView.destroy()
        }

        val store = ProfileStore.getInstance()
        val profile = store.getOrCreateProfile(profileName)

        val cookiesCleared = suspendCancellableCoroutine<Boolean> { cont ->
            profile.cookieManager.removeAllCookies { removed ->
                profile.cookieManager.flush()
                if (cont.isActive) cont.resume(removed)
            }
        }
        profile.webStorage.deleteAllData()

        val deleted = try {
            store.deleteProfile(profileName)
        } catch (_: IllegalStateException) {
            false
        }

        ClearProfileResult(
            cookiesCleared = cookiesCleared,
            profileDeleted = deleted,
        )
    }
}
