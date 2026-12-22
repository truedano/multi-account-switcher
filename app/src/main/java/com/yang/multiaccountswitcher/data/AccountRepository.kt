package com.yang.multiaccountswitcher.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yang.multiaccountswitcher.domain.AccountBackupCodec
import com.yang.multiaccountswitcher.domain.AccountBackupData
import com.yang.multiaccountswitcher.domain.AccountOrderer
import com.yang.multiaccountswitcher.domain.StartUrlNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

interface AccountRepository {
    val settings: Flow<AppSettings>

    suspend fun initializeIfNeeded()
    suspend fun addAccount(
        name: String? = null,
        rawStartUrl: String? = null,
        group: String? = null,
        note: String? = null,
    ): Result<Account>
    suspend fun deleteAccount(accountId: String): Result<Unit>
    suspend fun renameAccount(accountId: String, newName: String): Result<Unit>
    suspend fun updateAccountGroup(accountId: String, group: String?): Result<Unit>
    suspend fun updateAccountNote(accountId: String, note: String?): Result<Unit>
    suspend fun moveAccountUp(accountId: String)
    suspend fun moveAccountDown(accountId: String)
    suspend fun reorderAccounts(orderedIds: List<String>)
    suspend fun updateGlobalStartUrl(rawUrl: String): Result<String>
    suspend fun addSavedStartUrl(rawUrl: String): Result<String>
    suspend fun removeSavedStartUrl(url: String)
    suspend fun updateAccountStartUrl(accountId: String, rawUrl: String?): Result<String?>
    suspend fun updateLastUrl(accountId: String, url: String?)
    suspend fun clearAccountLastUrl(accountId: String)
    suspend fun replaceSettings(backup: AccountBackupData)
    suspend fun updateMaxCachedWebViews(maxSize: Int)
    suspend fun updateAppLockEnabled(enabled: Boolean)

    fun effectiveStartUrl(settings: AppSettings, account: Account): String? =
        account.startUrl?.takeIf { it.isNotBlank() } ?: settings.globalStartUrl
}

class DataStoreAccountRepository(
    private val dataStore: DataStore<Preferences>,
    private val defaultNameProvider: (Int) -> String = { "Account $it" },
) : AccountRepository {

    override val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        val globalStartUrl = prefs[KEY_GLOBAL_START_URL]?.takeIf { it.isNotBlank() }
        val rawSaved = decodeStringList(prefs[KEY_SAVED_START_URLS_JSON])
        val savedStartUrls = buildList {
            if (globalStartUrl != null && globalStartUrl !in rawSaved) add(globalStartUrl)
            rawSaved.forEach { if (it !in this) add(it) }
        }
        val accounts = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).sortedBy { it.sortOrder }
        val maxCached = (prefs[KEY_MAX_CACHED_WEBVIEWS] ?: DEFAULT_MAX_CACHED_WEBVIEWS)
            .coerceIn(MIN_CACHED_WEBVIEWS, MAX_CACHED_WEBVIEWS)
        val appLockEnabled = prefs[KEY_APP_LOCK_ENABLED] ?: false
        AppSettings(
            globalStartUrl = globalStartUrl,
            savedStartUrls = savedStartUrls,
            accounts = accounts,
            maxCachedWebViews = maxCached,
            appLockEnabled = appLockEnabled,
        )
    }

    override suspend fun initializeIfNeeded() {
        dataStore.edit { prefs ->
            if (prefs[KEY_ACCOUNTS_JSON].isNullOrBlank()) {
                prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(defaultAccounts())
            }
        }
    }

    override suspend fun addAccount(
        name: String?,
        rawStartUrl: String?,
        group: String?,
        note: String?,
    ): Result<Account> {
        val trimmedUrl = rawStartUrl?.trim().orEmpty()
        val normalizedUrl = if (trimmedUrl.isNotEmpty()) {
            StartUrlNormalizer.normalize(trimmedUrl).getOrElse {
                return Result.failure(it)
            }
        } else {
            null
        }
        val cleanedGroup = group?.trim()?.takeIf { it.isNotEmpty() }
        val cleanedNote = note?.trim()?.takeIf { it.isNotEmpty() }

        lateinit var created: Account
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val nextNumber = maxOf(
                prefs[KEY_NEXT_ACCOUNT_NUM] ?: (DEFAULT_ACCOUNT_COUNT + 1),
                current.size + 1,
                current.mapNotNull { it.id.removePrefix("acc_").toIntOrNull() }.maxOrNull()?.plus(1)
                    ?: (DEFAULT_ACCOUNT_COUNT + 1),
            )
            val displayName = name?.trim()?.takeIf { it.isNotEmpty() } ?: defaultNameProvider(nextNumber)
            created = Account(
                id = "acc_%02d".format(nextNumber),
                displayName = displayName,
                startUrl = normalizedUrl,
                lastUrl = null,
                sortOrder = current.size,
                group = cleanedGroup,
                note = cleanedNote,
            )
            prefs[KEY_NEXT_ACCOUNT_NUM] = nextNumber + 1
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(AccountOrderer.normalize(current + created))
        }
        return Result.success(created)
    }

    override suspend fun deleteAccount(accountId: String): Result<Unit> {
        var found = false
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val remaining = current.filterNot { account ->
                val match = account.id == accountId
                if (match) found = true
                match
            }
            if (found) {
                prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(AccountOrderer.normalize(remaining))
            }
        }
        return if (found) Result.success(Unit)
        else Result.failure(NoSuchElementException("Account not found: $accountId"))
    }

    override suspend fun renameAccount(accountId: String, newName: String): Result<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Account name cannot be blank"))
        }
        var found = false
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val updated = current.map { account ->
                if (account.id == accountId) {
                    found = true
                    account.copy(displayName = trimmed)
                } else {
                    account
                }
            }
            if (found) {
                prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(updated)
            }
        }
        return if (found) Result.success(Unit)
        else Result.failure(NoSuchElementException("Account not found: $accountId"))
    }

    override suspend fun updateAccountGroup(accountId: String, group: String?): Result<Unit> {
        val cleanedGroup = group?.trim()?.takeIf { it.isNotEmpty() }
        var found = false
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val updated = current.map { account ->
                if (account.id == accountId) {
                    found = true
                    account.copy(group = cleanedGroup)
                } else {
                    account
                }
            }
            if (found) {
                prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(updated)
            }
        }
        return if (found) Result.success(Unit)
        else Result.failure(NoSuchElementException("Account not found: $accountId"))
    }

    override suspend fun updateAccountNote(accountId: String, note: String?): Result<Unit> {
        val cleanedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        var found = false
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val updated = current.map { account ->
                if (account.id == accountId) {
                    found = true
                    account.copy(note = cleanedNote)
                } else {
                    account
                }
            }
            if (found) {
                prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(updated)
            }
        }
        return if (found) Result.success(Unit)
        else Result.failure(NoSuchElementException("Account not found: $accountId"))
    }

    override suspend fun moveAccountUp(accountId: String) {
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(AccountOrderer.moveUp(current, accountId))
        }
    }

    override suspend fun moveAccountDown(accountId: String) {
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(AccountOrderer.moveDown(current, accountId))
        }
    }

    override suspend fun reorderAccounts(orderedIds: List<String>) {
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(AccountOrderer.reorder(current, orderedIds))
        }
    }

    override suspend fun updateGlobalStartUrl(rawUrl: String): Result<String> {
        val normalized = StartUrlNormalizer.normalize(rawUrl).getOrElse {
            return Result.failure(it)
        }
        dataStore.edit { prefs ->
            prefs[KEY_GLOBAL_START_URL] = normalized
            val saved = decodeStringList(prefs[KEY_SAVED_START_URLS_JSON]).toMutableList()
            if (normalized !in saved) {
                saved.add(normalized)
                prefs[KEY_SAVED_START_URLS_JSON] = encodeStringList(saved)
            }
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val updated = current.map { account ->
                if (account.startUrl.isNullOrBlank()) account.copy(lastUrl = null) else account
            }
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(updated)
        }
        return Result.success(normalized)
    }

    override suspend fun addSavedStartUrl(rawUrl: String): Result<String> {
        val normalized = StartUrlNormalizer.normalize(rawUrl).getOrElse {
            return Result.failure(it)
        }
        dataStore.edit { prefs ->
            val currentGlobal = prefs[KEY_GLOBAL_START_URL]?.takeIf { it.isNotBlank() }
            val saved = decodeStringList(prefs[KEY_SAVED_START_URLS_JSON]).toMutableList()
            if (currentGlobal != null && currentGlobal !in saved) {
                saved.add(0, currentGlobal)
            }
            if (normalized !in saved) {
                saved.add(normalized)
            }
            prefs[KEY_SAVED_START_URLS_JSON] = encodeStringList(saved)
            if (currentGlobal == null) {
                prefs[KEY_GLOBAL_START_URL] = normalized
            }
        }
        return Result.success(normalized)
    }

    override suspend fun removeSavedStartUrl(url: String) {
        dataStore.edit { prefs ->
            val currentGlobal = prefs[KEY_GLOBAL_START_URL]?.takeIf { it.isNotBlank() }
            val saved = decodeStringList(prefs[KEY_SAVED_START_URLS_JSON])
                .let { list ->
                    if (currentGlobal != null && currentGlobal !in list) listOf(currentGlobal) + list else list
                }
                .filterNot { it == url }
            prefs[KEY_SAVED_START_URLS_JSON] = encodeStringList(saved)
            if (currentGlobal == url) {
                val nextGlobal = saved.firstOrNull()
                if (nextGlobal != null) {
                    prefs[KEY_GLOBAL_START_URL] = nextGlobal
                } else {
                    prefs.remove(KEY_GLOBAL_START_URL)
                }
            }
        }
    }

    override suspend fun updateAccountStartUrl(accountId: String, rawUrl: String?): Result<String?> {
        val trimmed = rawUrl?.trim().orEmpty()
        val normalized: String? = if (trimmed.isEmpty()) {
            null
        } else {
            StartUrlNormalizer.normalize(trimmed).getOrElse {
                return Result.failure(it)
            }
        }
        var found = false
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val updated = current.map { account ->
                if (account.id == accountId) {
                    found = true
                    account.copy(startUrl = normalized, lastUrl = null)
                } else {
                    account
                }
            }
            if (found) {
                prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(updated)
            }
        }
        return if (found) Result.success(normalized)
        else Result.failure(NoSuchElementException("Account not found: $accountId"))
    }

    override suspend fun updateLastUrl(accountId: String, url: String?) {
        val cleaned = url?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val updated = current.map { account ->
                if (account.id == accountId) account.copy(lastUrl = cleaned) else account
            }
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(updated)
        }
    }

    override suspend fun clearAccountLastUrl(accountId: String) {
        updateLastUrl(accountId, null)
    }

    override suspend fun replaceSettings(backup: AccountBackupData) {
        dataStore.edit { prefs ->
            val global = backup.globalStartUrl?.takeIf { it.isNotBlank() }
            if (global != null) {
                prefs[KEY_GLOBAL_START_URL] = global
            } else {
                prefs.remove(KEY_GLOBAL_START_URL)
            }
            prefs[KEY_SAVED_START_URLS_JSON] = encodeStringList(backup.savedStartUrls)

            val accounts = if (backup.accounts.isNotEmpty()) {
                AccountBackupCodec.toAccounts(backup.accounts)
            } else {
                decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
                    .map { it.copy(lastUrl = null) }
            }
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(AccountOrderer.normalize(accounts))
            prefs[KEY_NEXT_ACCOUNT_NUM] = maxOf(DEFAULT_ACCOUNT_COUNT + 1, accounts.size + 1)
        }
    }

    override suspend fun updateMaxCachedWebViews(maxSize: Int) {
        val clamped = maxSize.coerceIn(MIN_CACHED_WEBVIEWS, MAX_CACHED_WEBVIEWS)
        dataStore.edit { prefs ->
            prefs[KEY_MAX_CACHED_WEBVIEWS] = clamped
        }
    }

    override suspend fun updateAppLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_APP_LOCK_ENABLED] = enabled
        }
    }

    private fun defaultAccounts(): List<Account> = (1..DEFAULT_ACCOUNT_COUNT).map { index ->
        Account(
            id = "acc_%02d".format(index),
            displayName = defaultNameProvider(index),
            startUrl = null,
            lastUrl = null,
            sortOrder = index - 1,
        )
    }

    private fun encodeAccounts(accounts: List<Account>): String {
        val array = JSONArray()
        for (account in accounts) {
            val obj = JSONObject()
            obj.put("id", account.id)
            obj.put("displayName", account.displayName)
            obj.put("startUrl", account.startUrl ?: JSONObject.NULL)
            obj.put("lastUrl", account.lastUrl ?: JSONObject.NULL)
            obj.put("sortOrder", account.sortOrder)
            obj.put("group", account.group ?: JSONObject.NULL)
            obj.put("note", account.note ?: JSONObject.NULL)
            array.put(obj)
        }
        return array.toString()
    }

    private fun decodeAccounts(json: String?): List<Account> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            List(array.length()) { index ->
                val obj = array.getJSONObject(index)
                Account(
                    id = obj.getString("id"),
                    displayName = obj.getString("displayName"),
                    startUrl = obj.optStringOrNull("startUrl"),
                    lastUrl = obj.optStringOrNull("lastUrl"),
                    sortOrder = obj.optInt("sortOrder", index),
                    group = obj.optStringOrNull("group"),
                    note = obj.optStringOrNull("note"),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }

    private fun encodeStringList(items: List<String>): String {
        val array = JSONArray()
        items.forEach { array.put(it) }
        return array.toString()
    }

    private fun decodeStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            List(array.length()) { index -> array.getString(index) }
                .filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        const val DEFAULT_ACCOUNT_COUNT = 10
        const val DEFAULT_MAX_CACHED_WEBVIEWS = 3
        const val MIN_CACHED_WEBVIEWS = 2
        const val MAX_CACHED_WEBVIEWS = 5
        private val KEY_GLOBAL_START_URL = stringPreferencesKey("global_start_url")
        private val KEY_SAVED_START_URLS_JSON = stringPreferencesKey("saved_start_urls_json")
        private val KEY_ACCOUNTS_JSON = stringPreferencesKey("accounts_json")
        private val KEY_NEXT_ACCOUNT_NUM = androidx.datastore.preferences.core.intPreferencesKey("next_account_num")
        private val KEY_MAX_CACHED_WEBVIEWS = androidx.datastore.preferences.core.intPreferencesKey("max_cached_webviews")
        private val KEY_APP_LOCK_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("app_lock_enabled")
    }
}
