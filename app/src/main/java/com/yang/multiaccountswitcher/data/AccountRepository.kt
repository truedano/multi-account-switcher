package com.yang.multiaccountswitcher.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yang.multiaccountswitcher.domain.AccountOrderer
import com.yang.multiaccountswitcher.domain.StartUrlNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

interface AccountRepository {
    val settings: Flow<AppSettings>

    suspend fun initializeIfNeeded()
    suspend fun renameAccount(accountId: String, newName: String): Result<Unit>
    suspend fun moveAccountUp(accountId: String)
    suspend fun moveAccountDown(accountId: String)
    suspend fun updateGlobalStartUrl(rawUrl: String): Result<String>
    suspend fun updateAccountStartUrl(accountId: String, rawUrl: String?): Result<String?>
    suspend fun updateLastUrl(accountId: String, url: String?)
    suspend fun clearAccountLastUrl(accountId: String)

    fun effectiveStartUrl(settings: AppSettings, account: Account): String? =
        account.startUrl?.takeIf { it.isNotBlank() } ?: settings.globalStartUrl
}

class DataStoreAccountRepository(
    private val dataStore: DataStore<Preferences>,
) : AccountRepository {

    override val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        val globalStartUrl = prefs[KEY_GLOBAL_START_URL]?.takeIf { it.isNotBlank() }
        val accounts = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).sortedBy { it.sortOrder }
        AppSettings(
            globalStartUrl = globalStartUrl,
            accounts = accounts,
        )
    }

    override suspend fun initializeIfNeeded() {
        dataStore.edit { prefs ->
            if (prefs[KEY_ACCOUNTS_JSON].isNullOrBlank()) {
                prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(defaultAccounts())
            }
        }
    }

    override suspend fun renameAccount(accountId: String, newName: String): Result<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("帳號名稱不可為空白"))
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
        else Result.failure(NoSuchElementException("找不到帳號：$accountId"))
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

    override suspend fun updateGlobalStartUrl(rawUrl: String): Result<String> {
        val normalized = StartUrlNormalizer.normalize(rawUrl).getOrElse {
            return Result.failure(it)
        }
        dataStore.edit { prefs ->
            prefs[KEY_GLOBAL_START_URL] = normalized
            val current = decodeAccounts(prefs[KEY_ACCOUNTS_JSON]).ifEmpty { defaultAccounts() }
            val updated = current.map { account ->
                if (account.startUrl.isNullOrBlank()) account.copy(lastUrl = null) else account
            }
            prefs[KEY_ACCOUNTS_JSON] = encodeAccounts(updated)
        }
        return Result.success(normalized)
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
        else Result.failure(NoSuchElementException("找不到帳號：$accountId"))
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

    private fun defaultAccounts(): List<Account> = (1..DEFAULT_ACCOUNT_COUNT).map { index ->
        Account(
            id = "acc_%02d".format(index),
            displayName = "帳號 $index",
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

    companion object {
        const val DEFAULT_ACCOUNT_COUNT = 10
        private val KEY_GLOBAL_START_URL = stringPreferencesKey("global_start_url")
        private val KEY_ACCOUNTS_JSON = stringPreferencesKey("accounts_json")
    }
}
