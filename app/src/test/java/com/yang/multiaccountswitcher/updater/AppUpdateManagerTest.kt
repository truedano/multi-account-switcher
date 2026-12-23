package com.yang.multiaccountswitcher.updater

import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppUpdateManagerTest {

    @Test
    fun isNewerVersion_handlesPrefixAndSegmentCounts() {
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0", "v1.0.1"))
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0", "V1.1.0"))
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0", "2.0.0"))
        assertTrue(AppUpdateManager.isNewerVersion("1.0", "1.0.1"))

        assertFalse(AppUpdateManager.isNewerVersion("1.0.0", "v1.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.0.0", "1.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.2.0", "v1.1.9"))
        assertFalse(AppUpdateManager.isNewerVersion("2.0.0", "1.9.9"))
    }

    @Test
    fun parseLatestRelease_extractsApkAssetAndMetadata() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "body": "Bug fixes and improvements",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt",
                  "size": 128
                },
                {
                  "name": "multiAccountSwitcher-v1.2.0.apk",
                  "browser_download_url": "https://example.com/app.apk",
                  "size": 12345678
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateManager.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("v1.2.0", release!!.tagName)
        assertEquals("Bug fixes and improvements", release.body)
        assertEquals("https://example.com/app.apk", release.apkUrl)
        assertEquals(12345678L, release.apkSize)
    }

    @Test
    fun parseLatestRelease_returnsNullApkUrlWhenNoApkAsset() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "body": "",
              "assets": [
                {
                  "name": "notes.txt",
                  "browser_download_url": "https://example.com/notes.txt",
                  "size": 64
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateManager.parseLatestRelease(json)
        assertNotNull(release)
        assertNull(release!!.apkUrl)
    }

    @Test
    fun formatReleaseNotes_cleansMarkdownAndStripsCompareLine() {
        val raw = """
            ## What's Changed
            - 修正設定頁 **返回鍵** 行為
            * 支援 `viewport` 設定與 [說明文件](https://example.com)

            Full Changelog: https://github.com/truedano/multi-account-switcher/compare/v1.1.2...v1.1.3
        """.trimIndent()

        val expected = """
            What's Changed
            • 修正設定頁 返回鍵 行為
            • 支援 viewport 設定與 說明文件
        """.trimIndent()

        assertEquals(expected, AppUpdateManager.formatReleaseNotes(raw))
        assertNull(AppUpdateManager.formatReleaseNotes("   "))
        assertNull(AppUpdateManager.formatReleaseNotes("**Full Changelog**: https://example.com"))
    }

    @Test
    fun validateDownloadUrl_allowsOnlyHttpsGitHubHosts() {
        AppUpdateManager.validateDownloadUrl(URL("https://github.com/truedano/multi-account-switcher/releases/download/v1.0.1/app.apk"))
        AppUpdateManager.validateDownloadUrl(URL("https://objects.githubusercontent.com/github-production-release-asset/1234"))
        AppUpdateManager.validateDownloadUrl(URL("https://release-assets.githubusercontent.com/github-production-release-asset/1234"))

        assertThrows(SecurityException::class.java) {
            AppUpdateManager.validateDownloadUrl(URL("http://github.com/truedano/multi-account-switcher/releases/download/v1.0.1/app.apk"))
        }
        assertThrows(SecurityException::class.java) {
            AppUpdateManager.validateDownloadUrl(URL("https://evil-githubusercontent.com/app.apk"))
        }
        assertThrows(SecurityException::class.java) {
            AppUpdateManager.validateDownloadUrl(URL("https://example.com/app.apk"))
        }
        assertThrows(SecurityException::class.java) {
            AppUpdateManager.validateDownloadUrl(URL("file:///sdcard/app.apk"))
        }
    }

    @Test
    fun validateApkIdentity_rejectsPackageDowngradeAndSignatureMismatch() {
        val validCert = setOf("aabbcc")

        assertNull(
            AppUpdateManager.validateApkIdentity(
                expectedPackageName = "com.yang.multiaccountswitcher",
                actualPackageName = "com.yang.multiaccountswitcher",
                installedVersionCode = 10000L,
                archiveVersionCode = 10001L,
                expectedCertDigests = validCert,
                actualCertDigests = validCert,
            ),
        )
        assertNotNull(
            AppUpdateManager.validateApkIdentity(
                expectedPackageName = "com.yang.multiaccountswitcher",
                actualPackageName = "com.evil.clone",
                installedVersionCode = 10000L,
                archiveVersionCode = 10001L,
                expectedCertDigests = validCert,
                actualCertDigests = validCert,
            ),
        )
        assertNotNull(
            AppUpdateManager.validateApkIdentity(
                expectedPackageName = "com.yang.multiaccountswitcher",
                actualPackageName = "com.yang.multiaccountswitcher",
                installedVersionCode = 10000L,
                archiveVersionCode = 10000L,
                expectedCertDigests = validCert,
                actualCertDigests = validCert,
            ),
        )
        assertNotNull(
            AppUpdateManager.validateApkIdentity(
                expectedPackageName = "com.yang.multiaccountswitcher",
                actualPackageName = "com.yang.multiaccountswitcher",
                installedVersionCode = 10000L,
                archiveVersionCode = 9999L,
                expectedCertDigests = validCert,
                actualCertDigests = validCert,
            ),
        )
        assertNotNull(
            AppUpdateManager.validateApkIdentity(
                expectedPackageName = "com.yang.multiaccountswitcher",
                actualPackageName = "com.yang.multiaccountswitcher",
                installedVersionCode = 10000L,
                archiveVersionCode = 10001L,
                expectedCertDigests = validCert,
                actualCertDigests = emptySet(),
            ),
        )
        assertNotNull(
            AppUpdateManager.validateApkIdentity(
                expectedPackageName = "com.yang.multiaccountswitcher",
                actualPackageName = "com.yang.multiaccountswitcher",
                installedVersionCode = 10000L,
                archiveVersionCode = 10001L,
                expectedCertDigests = validCert,
                actualCertDigests = setOf("ddeeff"),
            ),
        )
    }
}
