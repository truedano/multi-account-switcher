package com.yang.multiaccountswitcher.ui

import android.webkit.WebView
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AccountRepository
import com.yang.multiaccountswitcher.data.AppSettings
import com.yang.multiaccountswitcher.domain.UrlPolicy
import com.yang.multiaccountswitcher.web.ProfileManager
import com.yang.multiaccountswitcher.web.WebViewPool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUiState(
    val isLoading: Boolean = true,
    val isMultiProfileSupported: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val activeAccountId: String? = null,
    val warmAccountIds: Set<String> = emptySet(),
    val showSettings: Boolean = false,
    val message: String? = null,
) {
    val activeAccount: Account?
        get() = activeAccountId?.let { id -> settings.accounts.firstOrNull { it.id == id } }
}

class AppViewModel(
    private val repository: AccountRepository,
    val profileManager: ProfileManager,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val webViewPool = WebViewPool(profileManager = profileManager)

    private val _uiState = MutableStateFlow(
        AppUiState(
            isMultiProfileSupported = profileManager.isMultiProfileSupported(),
            activeAccountId = savedStateHandle[KEY_ACTIVE_ACCOUNT_ID],
        ),
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.initializeIfNeeded()
            repository.settings.collect { settings ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        settings = settings,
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

    fun addAccount(name: String?, startUrlOverride: String?, group: String? = null): String? {
        val trimmedUrl = startUrlOverride?.trim().orEmpty()
        if (trimmedUrl.isNotEmpty()) {
            val normalized = UrlPolicy.normalizeStartUrl(trimmedUrl)
            if (normalized.isFailure) {
                return normalized.exceptionOrNull()?.message ?: "起始網址格式無效"
            }
        }
        viewModelScope.launch {
            val result = repository.addAccount(name, trimmedUrl.ifEmpty { null }, group)
            result.onSuccess { created ->
                showMessage("已新增「${created.displayName}」")
            }.onFailure { err ->
                showMessage(err.message ?: "新增帳號失敗")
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
                    message = "已刪除帳號槽位",
                )
            }
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(showSettings = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun renameAndEditAccount(
        accountId: String,
        newName: String,
        startUrlOverride: String?,
        group: String? = null,
    ): String? {
        val trimmedName = newName.trim()
        if (trimmedName.isEmpty()) return "帳號名稱不可為空白"

        val trimmedUrl = startUrlOverride?.trim().orEmpty()
        val existingAccount = _uiState.value.settings.accounts.firstOrNull { it.id == accountId }
        val existingOverride = existingAccount?.startUrl?.trim().orEmpty()
        val normalizedNewOverride = if (trimmedUrl.isNotEmpty()) {
            val normalized = UrlPolicy.normalizeStartUrl(trimmedUrl)
            if (normalized.isFailure) {
                return normalized.exceptionOrNull()?.message ?: "起始網址格式無效"
            }
            normalized.getOrNull().orEmpty()
        } else {
            ""
        }

        val normalizedGroup = group?.trim()?.takeIf { it.isNotEmpty() }
        val existingGroup = existingAccount?.group?.trim()?.takeIf { it.isNotEmpty() }

        viewModelScope.launch {
            repository.renameAccount(accountId, trimmedName)
            if (normalizedNewOverride != existingOverride) {
                repository.updateAccountStartUrl(accountId, normalizedNewOverride.ifEmpty { null })
            }
            if (normalizedGroup != existingGroup) {
                repository.updateAccountGroup(accountId, normalizedGroup)
            }
            showMessage("已更新帳號設定")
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

    fun updateGlobalStartUrl(rawUrl: String): String? {
        val normalized = UrlPolicy.normalizeStartUrl(rawUrl)
        if (normalized.isFailure) {
            return normalized.exceptionOrNull()?.message ?: "起始網址格式無效"
        }
        viewModelScope.launch {
            repository.updateGlobalStartUrl(rawUrl)
            showMessage("已設為預設網址：${normalized.getOrNull()}")
        }
        return null
    }

    fun addSavedStartUrl(rawUrl: String): String? {
        val normalized = UrlPolicy.normalizeStartUrl(rawUrl)
        if (normalized.isFailure) {
            return normalized.exceptionOrNull()?.message ?: "起始網址格式無效"
        }
        viewModelScope.launch {
            repository.addSavedStartUrl(rawUrl)
            showMessage("已加入常用網址：${normalized.getOrNull()}")
        }
        return null
    }

    fun removeSavedStartUrl(url: String) {
        viewModelScope.launch {
            repository.removeSavedStartUrl(url)
            showMessage("已移除常用網址")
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
                "已完全清除該帳號資料"
            } else {
                "已清除 Cookie 與網頁儲存（部分快取將於重啟後釋放）"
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

    fun showMessage(msg: String) {
        _uiState.update { it.copy(message = msg) }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(message = null) }
    }

    companion object {
        private const val KEY_ACTIVE_ACCOUNT_ID = "active_account_id"
    }
}
