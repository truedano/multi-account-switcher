package com.yang.multiaccountswitcher.ui

import android.net.Uri
import android.webkit.WebView
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yang.multiaccountswitcher.R
import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AccountRepository
import com.yang.multiaccountswitcher.data.AppSettings
import com.yang.multiaccountswitcher.data.DownloadHistoryStore
import com.yang.multiaccountswitcher.domain.AccountBackupCodec
import com.yang.multiaccountswitcher.domain.AccountBackupData
import com.yang.multiaccountswitcher.domain.InvalidStartUrlException
import com.yang.multiaccountswitcher.domain.StartUrlError
import com.yang.multiaccountswitcher.domain.UrlPolicy
import com.yang.multiaccountswitcher.web.ActiveDownloadProgress
import com.yang.multiaccountswitcher.web.ProfileManager
import com.yang.multiaccountswitcher.web.SavedDownload
import com.yang.multiaccountswitcher.web.WebViewPool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MessageAction(
    val label: UiText,
    val onAction: () -> Unit,
)

enum class DownloadItemStatus {
    IN_PROGRESS,
    COMPLETED,
    FAILED,
}

data class DownloadRecord(
    val id: String,
    val filename: String,
    val status: DownloadItemStatus,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val uri: Uri? = null,
    val mimeType: String? = null,
    val errorMessage: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) {
            (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

data class AppUiState(
    val isLoading: Boolean = true,
    val isMultiProfileSupported: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val activeAccountId: String? = null,
    val warmAccountIds: Set<String> = emptySet(),
    val showSettings: Boolean = false,
    val showDownloads: Boolean = false,
    val message: UiText? = null,
    val messageAction: MessageAction? = null,
) {
    val activeAccount: Account?
        get() = activeAccountId?.let { id -> settings.accounts.firstOrNull { it.id == id } }
}

class AppViewModel(
    private val repository: AccountRepository,
    val profileManager: ProfileManager,
    private val savedStateHandle: SavedStateHandle,
    private val downloadHistoryStore: DownloadHistoryStore? = null,
) : ViewModel() {

    val webViewPool = WebViewPool(profileManager = profileManager)
    private val trackedDownloadIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    private val downloadRecordsMap = linkedMapOf<String, DownloadRecord>()
    private val _downloads = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val downloads: StateFlow<List<DownloadRecord>> = _downloads.asStateFlow()

    fun trackDownload(downloadId: Long, filename: String? = null) {
        trackedDownloadIds.add(downloadId)
        if (!filename.isNullOrBlank()) {
            upsertDownloadRecord(
                DownloadRecord(
                    id = "dm:$downloadId",
                    filename = filename,
                    status = DownloadItemStatus.IN_PROGRESS,
                ),
                persist = true,
            )
        }
    }

    fun consumeTrackedDownload(downloadId: Long): Boolean {
        return trackedDownloadIds.remove(downloadId)
    }

    fun trackedDownloadIdsSnapshot(): Set<Long> = trackedDownloadIds.toSet()

    fun applySystemDownloadProgress(items: List<ActiveDownloadProgress>) {
        synchronized(downloadRecordsMap) {
            for (item in items) {
                val existing = downloadRecordsMap[item.id]
                if (existing != null && existing.status != DownloadItemStatus.IN_PROGRESS) continue
                downloadRecordsMap[item.id] = DownloadRecord(
                    id = item.id,
                    filename = item.filename,
                    status = DownloadItemStatus.IN_PROGRESS,
                    bytesDownloaded = item.bytesDownloaded,
                    totalBytes = item.totalBytes,
                    updatedAtMillis = existing?.updatedAtMillis ?: System.currentTimeMillis(),
                )
            }
            publishDownloadsLocked()
        }
    }

    fun updateBlobDownloadProgress(
        requestId: String,
        filename: String,
        bytesDownloaded: Long,
        totalBytes: Long,
    ) {
        upsertDownloadRecord(
            DownloadRecord(
                id = "blob:$requestId",
                filename = filename,
                status = DownloadItemStatus.IN_PROGRESS,
                bytesDownloaded = bytesDownloaded,
                totalBytes = totalBytes,
            ),
        )
    }

    fun markDownloadCompleted(id: String, saved: SavedDownload) {
        upsertDownloadRecord(
            DownloadRecord(
                id = id,
                filename = saved.filename,
                status = DownloadItemStatus.COMPLETED,
                bytesDownloaded = if (saved.mimeType.isNotEmpty()) {
                    downloadRecordsMap[id]?.bytesDownloaded ?: 0L
                } else 0L,
                totalBytes = downloadRecordsMap[id]?.totalBytes ?: -1L,
                uri = saved.uri,
                mimeType = saved.mimeType,
            ),
            persist = true,
        )
    }

    fun markSystemDownloadCompleted(
        downloadId: Long,
        filename: String,
        uri: Uri?,
        mimeType: String?,
    ) {
        val id = "dm:$downloadId"
        val prev = synchronized(downloadRecordsMap) { downloadRecordsMap[id] }
        upsertDownloadRecord(
            DownloadRecord(
                id = id,
                filename = filename,
                status = DownloadItemStatus.COMPLETED,
                bytesDownloaded = prev?.totalBytes?.takeIf { it > 0L } ?: prev?.bytesDownloaded ?: 0L,
                totalBytes = prev?.totalBytes ?: -1L,
                uri = uri,
                mimeType = mimeType,
            ),
            persist = true,
        )
    }

    fun markDownloadFailed(id: String, filename: String, errorMessage: String) {
        upsertDownloadRecord(
            DownloadRecord(
                id = id,
                filename = filename,
                status = DownloadItemStatus.FAILED,
                errorMessage = errorMessage,
            ),
            persist = true,
        )
    }

    fun clearFinishedDownloads() {
        val snapshot = synchronized(downloadRecordsMap) {
            val iter = downloadRecordsMap.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (entry.value.status != DownloadItemStatus.IN_PROGRESS) {
                    iter.remove()
                }
            }
            publishDownloadsLocked()
            _downloads.value
        }
        persistDownloadsAsync(snapshot)
    }

    private fun upsertDownloadRecord(record: DownloadRecord, persist: Boolean = false) {
        val snapshot = synchronized(downloadRecordsMap) {
            downloadRecordsMap[record.id] = record
            trimDownloadRecordsLocked()
            publishDownloadsLocked()
            if (persist) _downloads.value else null
        }
        if (snapshot != null) {
            persistDownloadsAsync(snapshot)
        }
    }

    private fun persistDownloadsAsync(records: List<DownloadRecord>) {
        val store = downloadHistoryStore ?: return
        viewModelScope.launch {
            store.save(records)
        }
    }

    private fun trimDownloadRecordsLocked() {
        if (downloadRecordsMap.size <= MAX_DOWNLOAD_RECORDS) return
        val removable = downloadRecordsMap.entries
            .filter { it.value.status != DownloadItemStatus.IN_PROGRESS }
            .sortedBy { it.value.updatedAtMillis }
        for (entry in removable) {
            if (downloadRecordsMap.size <= MAX_DOWNLOAD_RECORDS) break
            downloadRecordsMap.remove(entry.key)
        }
    }

    private fun publishDownloadsLocked() {
        _downloads.value = downloadRecordsMap.values
            .sortedWith(
                compareBy<DownloadRecord> { it.status != DownloadItemStatus.IN_PROGRESS }
                    .thenByDescending { it.updatedAtMillis },
            )
    }

    private val _uiState = MutableStateFlow(
        AppUiState(
            isMultiProfileSupported = profileManager.isMultiProfileSupported(),
            activeAccountId = savedStateHandle[KEY_ACTIVE_ACCOUNT_ID],
        ),
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    init {
        if (downloadHistoryStore != null) {
            viewModelScope.launch {
                val restored = downloadHistoryStore.load()
                if (restored.isNotEmpty()) {
                    synchronized(downloadRecordsMap) {
                        restored.forEach { record ->
                            if (record.id !in downloadRecordsMap) {
                                downloadRecordsMap[record.id] = record
                                if (record.status == DownloadItemStatus.IN_PROGRESS && record.id.startsWith("dm:")) {
                                    record.id.removePrefix("dm:").toLongOrNull()?.let { dmId ->
                                        trackedDownloadIds.add(dmId)
                                    }
                                }
                            }
                        }
                        trimDownloadRecordsLocked()
                        publishDownloadsLocked()
                    }
                }
            }
        }
        viewModelScope.launch {
            repository.initializeIfNeeded()
            repository.settings.collect { settings ->
                webViewPool.updateMaxSize(settings.maxCachedWebViews, _uiState.value.activeAccountId)
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        settings = settings,
                        warmAccountIds = webViewPool.cachedIds(),
                    )
                }
            }
        }
    }

    fun effectiveStartUrl(account: Account): String? =
        repository.effectiveStartUrl(_uiState.value.settings, account)

    fun syncWarmAccounts() {
        _uiState.update { it.copy(warmAccountIds = webViewPool.cachedIds()) }
    }

    fun openAccount(accountId: String) {
        savedStateHandle[KEY_ACTIVE_ACCOUNT_ID] = accountId
        _uiState.update {
            it.copy(
                activeAccountId = accountId,
                showSettings = false,
                warmAccountIds = webViewPool.cachedIds(),
            )
        }
    }

    fun backToList() {
        _uiState.value.activeAccountId?.let { profileManager.flushCookies(it) }
        savedStateHandle[KEY_ACTIVE_ACCOUNT_ID] = null
        _uiState.update {
            it.copy(
                activeAccountId = null,
                warmAccountIds = webViewPool.cachedIds(),
            )
        }
    }

    fun addAccount(
        name: String?,
        startUrlOverride: String?,
        group: String? = null,
        note: String? = null,
    ): UiText? {
        val trimmedUrl = startUrlOverride?.trim().orEmpty()
        if (trimmedUrl.isNotEmpty()) {
            val normalized = UrlPolicy.normalizeStartUrl(trimmedUrl)
            if (normalized.isFailure) {
                return normalized.exceptionOrNull().toStartUrlUiText()
            }
        }
        viewModelScope.launch {
            val result = repository.addAccount(name, trimmedUrl.ifEmpty { null }, group, note)
            result.onSuccess { created ->
                showMessage(UiText.Resource(R.string.msg_account_added, created.displayName))
            }.onFailure { err ->
                showMessage(
                    err.message?.let { UiText.Dynamic(it) }
                        ?: UiText.Resource(R.string.msg_account_add_failed),
                )
            }
        }
        return null
    }

    fun deleteAccount(accountId: String) {
        viewModelScope.launch {
            val pooled = webViewPool.remove(accountId)
            profileManager.clearAccountData(accountId, pooled)
            repository.deleteAccount(accountId)
            if (_uiState.value.activeAccountId == accountId) {
                savedStateHandle[KEY_ACTIVE_ACCOUNT_ID] = null
            }
            _uiState.update { state ->
                state.copy(
                    activeAccountId = if (state.activeAccountId == accountId) null else state.activeAccountId,
                    warmAccountIds = webViewPool.cachedIds(),
                    message = UiText.Resource(R.string.msg_account_deleted),
                )
            }
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(showSettings = true, showDownloads = false) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun openDownloads() {
        _uiState.update { it.copy(showDownloads = true, showSettings = false) }
    }

    fun closeDownloads() {
        _uiState.update { it.copy(showDownloads = false) }
    }

    fun renameAndEditAccount(
        accountId: String,
        newName: String,
        startUrlOverride: String?,
        group: String? = null,
        note: String? = null,
    ): UiText? {
        val trimmedName = newName.trim()
        if (trimmedName.isEmpty()) return UiText.Resource(R.string.error_account_name_blank)

        val trimmedUrl = startUrlOverride?.trim().orEmpty()
        val existingAccount = _uiState.value.settings.accounts.firstOrNull { it.id == accountId }
        val existingOverride = existingAccount?.startUrl?.trim().orEmpty()
        val normalizedNewOverride = if (trimmedUrl.isNotEmpty()) {
            val normalized = UrlPolicy.normalizeStartUrl(trimmedUrl)
            if (normalized.isFailure) {
                return normalized.exceptionOrNull().toStartUrlUiText()
            }
            normalized.getOrNull().orEmpty()
        } else {
            ""
        }

        val normalizedGroup = group?.trim()?.takeIf { it.isNotEmpty() }
        val existingGroup = existingAccount?.group?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        val existingNote = existingAccount?.note?.trim()?.takeIf { it.isNotEmpty() }

        viewModelScope.launch {
            repository.renameAccount(accountId, trimmedName)
            if (normalizedNewOverride != existingOverride) {
                repository.updateAccountStartUrl(accountId, normalizedNewOverride.ifEmpty { null })
            }
            if (normalizedGroup != existingGroup) {
                repository.updateAccountGroup(accountId, normalizedGroup)
            }
            if (normalizedNote != existingNote) {
                repository.updateAccountNote(accountId, normalizedNote)
            }
            showMessage(UiText.Resource(R.string.msg_account_updated))
        }
        return null
    }

    fun moveAccountUp(accountId: String) {
        viewModelScope.launch { repository.moveAccountUp(accountId) }
    }

    fun moveAccountDown(accountId: String) {
        viewModelScope.launch { repository.moveAccountDown(accountId) }
    }

    fun reorderAccounts(orderedIds: List<String>) {
        viewModelScope.launch { repository.reorderAccounts(orderedIds) }
    }

    fun updateGlobalStartUrl(rawUrl: String): UiText? {
        val normalized = UrlPolicy.normalizeStartUrl(rawUrl)
        if (normalized.isFailure) {
            return normalized.exceptionOrNull().toStartUrlUiText()
        }
        viewModelScope.launch {
            repository.updateGlobalStartUrl(rawUrl)
            showMessage(UiText.Resource(R.string.msg_default_url_set, normalized.getOrNull().orEmpty()))
        }
        return null
    }

    fun addSavedStartUrl(rawUrl: String): UiText? {
        val normalized = UrlPolicy.normalizeStartUrl(rawUrl)
        if (normalized.isFailure) {
            return normalized.exceptionOrNull().toStartUrlUiText()
        }
        viewModelScope.launch {
            repository.addSavedStartUrl(rawUrl)
            showMessage(UiText.Resource(R.string.msg_saved_url_added, normalized.getOrNull().orEmpty()))
        }
        return null
    }

    fun removeSavedStartUrl(url: String) {
        viewModelScope.launch {
            repository.removeSavedStartUrl(url)
            showMessage(UiText.Resource(R.string.msg_saved_url_removed))
        }
    }

    fun updateMaxCachedWebViews(maxSize: Int) {
        viewModelScope.launch {
            repository.updateMaxCachedWebViews(maxSize)
        }
    }

    fun updateAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAppLockEnabled(enabled)
        }
    }

    fun exportSettingsJson(): String = AccountBackupCodec.encode(_uiState.value.settings)

    fun importSettings(backup: AccountBackupData) {
        viewModelScope.launch {
            repository.replaceSettings(backup)
            val currentActive = _uiState.value.activeAccountId
            if (currentActive != null && backup.accounts.isNotEmpty()) {
                val maxIndex = backup.accounts.size
                val currentIdx = currentActive.removePrefix("acc_").toIntOrNull()
                if (currentIdx == null || currentIdx !in 1..maxIndex) {
                    savedStateHandle[KEY_ACTIVE_ACCOUNT_ID] = null
                    _uiState.update { it.copy(activeAccountId = null) }
                }
            }
            showMessage(
                UiText.Resource(
                    R.string.msg_settings_imported,
                    backup.accounts.size,
                    backup.savedStartUrls.size,
                ),
            )
        }
    }

    fun updateLastUrl(accountId: String, url: String?) {
        if (!UrlPolicy.isPersistableLastUrl(url)) return
        viewModelScope.launch {
            repository.updateLastUrl(accountId, url)
        }
    }

    fun flushCookies(accountId: String) {
        profileManager.flushCookies(accountId)
    }

    fun clearAccountData(
        accountId: String,
        activeWebView: WebView?,
        onCompleted: () -> Unit,
    ) {
        viewModelScope.launch {
            val pooled = webViewPool.remove(accountId)
            val result = profileManager.clearAccountData(accountId, pooled ?: activeWebView)
            repository.clearAccountLastUrl(accountId)
            val note = if (result.profileDeleted) {
                UiText.Resource(R.string.msg_account_cleared_full)
            } else {
                UiText.Resource(R.string.msg_account_cleared_partial)
            }
            showMessage(note)
            onCompleted()
        }
    }

    fun trimBackgroundWebViews() {
        webViewPool.trimBackground(_uiState.value.activeAccountId)
        syncWarmAccounts()
    }

    override fun onCleared() {
        webViewPool.clearAll()
        super.onCleared()
    }

    fun showMessage(msg: UiText) {
        _uiState.update { it.copy(message = msg, messageAction = null) }
    }

    fun showMessageWithAction(msg: UiText, actionLabel: UiText, onAction: () -> Unit) {
        _uiState.update {
            it.copy(
                message = msg,
                messageAction = MessageAction(label = actionLabel, onAction = onAction),
            )
        }
    }

    fun showMessage(msg: String) {
        showMessage(UiText.Dynamic(msg))
    }

    fun dismissMessage() {
        _uiState.update { it.copy(message = null, messageAction = null) }
    }

    private fun Throwable?.toStartUrlUiText(): UiText = when ((this as? InvalidStartUrlException)?.error) {
        StartUrlError.Blank -> UiText.Resource(R.string.error_url_blank)
        StartUrlError.ContainsWhitespace -> UiText.Resource(R.string.error_url_whitespace)
        StartUrlError.InvalidFormat -> UiText.Resource(R.string.error_url_invalid_format)
        StartUrlError.UnsupportedScheme -> UiText.Resource(R.string.error_url_invalid_scheme)
        StartUrlError.MissingHost -> UiText.Resource(R.string.error_url_missing_host)
        null -> UiText.Resource(R.string.error_url_invalid_format)
    }

    companion object {
        private const val KEY_ACTIVE_ACCOUNT_ID = "active_account_id"
        private const val MAX_DOWNLOAD_RECORDS = 50
    }
}
