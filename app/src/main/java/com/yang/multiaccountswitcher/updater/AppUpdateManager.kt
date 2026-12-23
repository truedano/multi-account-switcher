package com.yang.multiaccountswitcher.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.yang.multiaccountswitcher.BuildConfig
import com.yang.multiaccountswitcher.R
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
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
            val apkFile = File(updateDir, "update.apk")
            if (apkFile.exists()) {
                apkFile.delete()
            }

            conn.inputStream.use { input ->
                FileOutputStream(apkFile).use { output ->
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

            if (apkFile.length() <= 0L || (totalBytes > 0L && apkFile.length() != totalBytes)) {
                apkFile.delete()
                _uiState.value = UpdateUiState.Error(
                    context.getString(R.string.update_error_download_incomplete),
                )
                return@withContext
            }

            _uiState.value = UpdateUiState.DownloadCompleted(apkFile)
        } catch (e: Exception) {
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

    private fun openWithRedirects(startUrl: String, maxRedirects: Int = 5): HttpURLConnection {
        var currentUrl = startUrl
        repeat(maxRedirects) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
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
                val nextUrl = conn.getHeaderField("Location")
                conn.disconnect()
                if (nextUrl.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                currentUrl = URL(URL(currentUrl), nextUrl).toString()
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
