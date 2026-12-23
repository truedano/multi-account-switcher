package com.yang.multiaccountswitcher.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.yang.multiaccountswitcher.BuildConfig
import com.yang.multiaccountswitcher.R
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class GitHubReleaseInfo(
    val tagName: String,
    val body: String?,
    val apkUrl: String?,
    val apkSize: Long,
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseNotes: String,
        val apkUrl: String,
        val apkSize: Long,
    ) : UpdateUiState
    data class Downloading(val progressPercent: Int?) : UpdateUiState
    data class DownloadCompleted(val apkFile: File) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

class AppUpdateManager(
    private val context: Context,
) {
    private val _uiState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    suspend fun checkForUpdates(
        owner: String = DEFAULT_OWNER,
        repo: String = DEFAULT_REPO,
        isManual: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        _uiState.value = UpdateUiState.Checking
        var conn: HttpURLConnection? = null
        try {
            val apiUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
            conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MultiAccountSwitcher/${BuildConfig.VERSION_NAME}")
            }

            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                _uiState.value = if (isManual) {
                    UpdateUiState.Error(context.getString(R.string.update_error_not_found))
                } else {
                    UpdateUiState.Idle
                }
                return@withContext
            }
            if (code !in 200..299) {
                _uiState.value = if (isManual) {
                    UpdateUiState.Error(context.getString(R.string.update_error_check_failed, "HTTP $code"))
                } else {
                    UpdateUiState.Idle
                }
                return@withContext
            }

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = parseLatestRelease(body)
            val currentVersion = BuildConfig.VERSION_NAME

            if (release != null &&
                release.apkUrl != null &&
                isNewerVersion(current = currentVersion, remote = release.tagName)
            ) {
                _uiState.value = UpdateUiState.UpdateAvailable(
                    currentVersion = currentVersion,
                    latestVersion = release.tagName.removePrefix("v").removePrefix("V"),
                    releaseNotes = formatReleaseNotes(release.body)
                        ?: context.getString(R.string.update_notes_default),
                    apkUrl = release.apkUrl,
                    apkSize = release.apkSize,
                )
            } else {
                _uiState.value = if (isManual) UpdateUiState.UpToDate(currentVersion) else UpdateUiState.Idle
            }
        } catch (e: Exception) {
            _uiState.value = if (isManual) {
                UpdateUiState.Error(
                    context.getString(
                        R.string.update_error_check_failed,
                        e.localizedMessage ?: "Network error",
                    ),
                )
            } else {
                UpdateUiState.Idle
            }
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadApk(apkUrl: String) = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        var apkFile: File? = null
        try {
            _uiState.value = UpdateUiState.Downloading(null)
            conn = openWithRedirects(apkUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                _uiState.value = UpdateUiState.Error(
                    context.getString(R.string.update_error_download_http, code),
                )
                return@withContext
            }

            val totalBytes = conn.contentLengthLong
            if (totalBytes > 0L) {
                _uiState.value = UpdateUiState.Downloading(0)
            }
            val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val targetFile = File(updateDir, "update.apk")
            apkFile = targetFile
            if (targetFile.exists()) {
                targetFile.delete()
            }

            conn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var read: Int
                    var totalRead = 0L
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        totalRead += read
                        if (totalBytes > 0L) {
                            val percent = ((totalRead * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            _uiState.value = UpdateUiState.Downloading(percent)
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.length() <= 0L || (totalBytes > 0L && targetFile.length() != totalBytes)) {
                targetFile.delete()
                _uiState.value = UpdateUiState.Error(
                    context.getString(R.string.update_error_download_incomplete),
                )
                return@withContext
            }

            val verificationError = verifyDownloadedApk(targetFile)
            if (verificationError != null) {
                targetFile.delete()
                _uiState.value = UpdateUiState.Error(
                    context.getString(R.string.update_error_verification_failed, verificationError),
                )
                return@withContext
            }

            _uiState.value = UpdateUiState.DownloadCompleted(targetFile)
        } catch (e: Exception) {
            apkFile?.delete()
            _uiState.value = UpdateUiState.Error(
                context.getString(
                    R.string.update_error_download_failed,
                    e.localizedMessage ?: "Unknown error",
                ),
            )
        } finally {
            conn?.disconnect()
        }
    }

    fun installApk(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
            return
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    fun dismissUpdate() {
        _uiState.value = UpdateUiState.Idle
    }

    private fun verifyDownloadedApk(apkFile: File): String? {
        val pm = context.packageManager
        val flags = signingPackageInfoFlags()
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath, flags)
            ?: return "Unable to parse APK metadata"
        val installedInfo = getPackageInfoCompat(pm, context.packageName, flags)

        return validateApkIdentity(
            expectedPackageName = context.packageName,
            actualPackageName = archiveInfo.packageName,
            installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo),
            archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo),
            expectedCertDigests = extractSigningCertSha256Set(installedInfo),
            actualCertDigests = extractSigningCertSha256Set(archiveInfo),
        )
    }

    private fun signingPackageInfoFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    private fun getPackageArchiveInfoCompat(
        pm: PackageManager,
        archivePath: String,
        flags: Int,
    ): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(archivePath, flags)
        }

    private fun getPackageInfoCompat(
        pm: PackageManager,
        packageName: String,
        flags: Int,
    ): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }

    private fun extractSigningCertSha256Set(packageInfo: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures
        }
        return signatures
            ?.map { sha256Hex(it.toByteArray()) }
            ?.toSet()
            .orEmpty()
    }

    private fun openWithRedirects(startUrl: String, maxRedirects: Int = 5): HttpURLConnection {
        var currentUrl = URL(startUrl)
        validateDownloadUrl(currentUrl)

        repeat(maxRedirects) {
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = TIMEOUT_MS
                readTimeout = DOWNLOAD_TIMEOUT_MS
                setRequestProperty("User-Agent", "MultiAccountSwitcher/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in listOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308,
                )
            ) {
                val nextLocation = conn.getHeaderField("Location")
                conn.disconnect()
                if (nextLocation.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                val nextUrl = URL(currentUrl, nextLocation)
                validateDownloadUrl(nextUrl)
                currentUrl = nextUrl
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    companion object {
        const val DEFAULT_OWNER = "truedano"
        const val DEFAULT_REPO = "multi-account-switcher"
        private const val TIMEOUT_MS = 10_000
        private const val DOWNLOAD_TIMEOUT_MS = 60_000

        fun isAllowedDownloadHost(rawHost: String?): Boolean {
            val host = rawHost?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
            return host == "github.com" ||
                host == "githubusercontent.com" ||
                host.endsWith(".githubusercontent.com")
        }

        fun validateDownloadUrl(url: URL) {
            if (!url.protocol.equals("https", ignoreCase = true)) {
                throw SecurityException("Only HTTPS update URLs are allowed: ${url.protocol}")
            }
            if (!isAllowedDownloadHost(url.host)) {
                throw SecurityException("Untrusted update host: ${url.host}")
            }
        }

        fun validateApkIdentity(
            expectedPackageName: String,
            actualPackageName: String?,
            installedVersionCode: Long,
            archiveVersionCode: Long,
            expectedCertDigests: Set<String>,
            actualCertDigests: Set<String>,
        ): String? {
            if (actualPackageName != expectedPackageName) {
                return "Package name mismatch"
            }
            if (archiveVersionCode <= installedVersionCode) {
                return "APK version code is not newer than installed version"
            }
            if (expectedCertDigests.isEmpty() || actualCertDigests.isEmpty()) {
                return "Missing signing certificate"
            }
            if (expectedCertDigests != actualCertDigests) {
                return "Signing certificate mismatch"
            }
            return null
        }

        internal fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun isNewerVersion(current: String, remote: String): Boolean {
            val cleanCurrent = current.removePrefix("v").removePrefix("V").trim()
            val cleanRemote = remote.removePrefix("v").removePrefix("V").trim()

            val currentParts = cleanCurrent.split(".").map { it.toIntOrNull() ?: 0 }
            val remoteParts = cleanRemote.split(".").map { it.toIntOrNull() ?: 0 }

            val maxLength = maxOf(currentParts.size, remoteParts.size)
            for (i in 0 until maxLength) {
                val currentPart = currentParts.getOrElse(i) { 0 }
                val remotePart = remoteParts.getOrElse(i) { 0 }
                if (remotePart > currentPart) return true
                if (remotePart < currentPart) return false
            }
            return false
        }

        fun formatReleaseNotes(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val lines = raw.lines()
                .map { line ->
                    var text = line.trim()
                    if (text.startsWith("#")) {
                        text = text.trimStart('#').trim()
                    }
                    text = text.replace(Regex("""\[([^\]]+)\]\([^)]+\)"""), "$1")
                    text = text.replace("**", "").replace("__", "")
                    text = text.replace("`", "")
                    if (text.startsWith("- ") || text.startsWith("* ")) {
                        text = "• " + text.substring(2).trim()
                    }
                    text
                }
                .filter { line ->
                    line.isNotBlank() &&
                        !line.startsWith("Full Changelog:", ignoreCase = true)
                }
            return lines.joinToString("\n").takeIf { it.isNotBlank() }
        }

        fun parseLatestRelease(json: String): GitHubReleaseInfo? {
            return runCatching {
                val root = JSONObject(json)
                val tagName = root.optString("tag_name").takeIf { it.isNotBlank() } ?: return null
                val body = if (root.isNull("body")) null else root.optString("body")
                val assets = root.optJSONArray("assets")

                var apkUrl: String? = null
                var apkSize = 0L
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }
                GitHubReleaseInfo(
                    tagName = tagName,
                    body = body,
                    apkUrl = apkUrl,
                    apkSize = apkSize,
                )
            }.getOrNull()
        }
    }
}
