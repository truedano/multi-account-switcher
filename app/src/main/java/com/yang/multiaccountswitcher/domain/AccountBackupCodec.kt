package com.yang.multiaccountswitcher.domain

import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AppSettings
import org.json.JSONArray
import org.json.JSONObject

data class BackupAccountEntry(
    val displayName: String,
    val startUrl: String? = null,
    val group: String? = null,
    val note: String? = null,
)

data class AccountBackupData(
    val globalStartUrl: String? = null,
    val savedStartUrls: List<String> = emptyList(),
    val accounts: List<BackupAccountEntry> = emptyList(),
)

sealed interface BackupDecodeError {
    data object InvalidJson : BackupDecodeError
    data object UnsupportedFormat : BackupDecodeError
    data object UnsupportedVersion : BackupDecodeError
    data object TooManyAccounts : BackupDecodeError
    data object EmptyBackup : BackupDecodeError
}

class InvalidBackupException(val error: BackupDecodeError) : IllegalArgumentException(error.toString())

object AccountBackupCodec {
    const val FORMAT_ID = "multi-account-switcher-backup"
    const val CURRENT_VERSION = 1
    const val MAX_BACKUP_BYTES = 1024 * 1024
    const val MAX_ACCOUNTS = 200

    fun encode(settings: AppSettings): String {
        val root = JSONObject()
        root.put("format", FORMAT_ID)
        root.put("version", CURRENT_VERSION)
        root.put("globalStartUrl", settings.globalStartUrl ?: JSONObject.NULL)

        val savedArray = JSONArray()
        settings.savedStartUrls.forEach { url -> savedArray.put(url) }
        root.put("savedStartUrls", savedArray)

        val accountsArray = JSONArray()
        settings.accounts.sortedBy { it.sortOrder }.forEach { account ->
            val obj = JSONObject()
            obj.put("displayName", account.displayName)
            obj.put("group", account.group ?: JSONObject.NULL)
            obj.put("startUrl", account.startUrl ?: JSONObject.NULL)
            obj.put("note", account.note ?: JSONObject.NULL)
            obj.put("sortOrder", account.sortOrder)
            accountsArray.put(obj)
        }
        root.put("accounts", accountsArray)

        return root.toString(2)
    }

    fun decode(rawJson: String): Result<AccountBackupData> {
        val cleaned = rawJson.removePrefix("\uFEFF").trim()
        val root = try {
            JSONObject(cleaned)
        } catch (_: Exception) {
            return Result.failure(InvalidBackupException(BackupDecodeError.InvalidJson))
        }

        if (root.optString("format") != FORMAT_ID) {
            return Result.failure(InvalidBackupException(BackupDecodeError.UnsupportedFormat))
        }
        if (root.optInt("version", -1) != CURRENT_VERSION) {
            return Result.failure(InvalidBackupException(BackupDecodeError.UnsupportedVersion))
        }

        val normalizedGlobal = root.optStringOrNull("globalStartUrl")?.let { raw ->
            StartUrlNormalizer.normalize(raw).getOrNull()
        }

        val savedList = mutableListOf<String>()
        val savedArray = root.optJSONArray("savedStartUrls")
        if (savedArray != null) {
            for (i in 0 until savedArray.length()) {
                val raw = savedArray.optString(i).takeIf { it.isNotBlank() } ?: continue
                val normalized = StartUrlNormalizer.normalize(raw).getOrNull() ?: continue
                if (normalized !in savedList) {
                    savedList.add(normalized)
                }
            }
        }
        if (normalizedGlobal != null && normalizedGlobal !in savedList) {
            savedList.add(0, normalizedGlobal)
        }

        val accountsArray = root.optJSONArray("accounts")
        if (accountsArray != null && accountsArray.length() > MAX_ACCOUNTS) {
            return Result.failure(InvalidBackupException(BackupDecodeError.TooManyAccounts))
        }

        val parsedAccounts = mutableListOf<Pair<Int, BackupAccountEntry>>()
        if (accountsArray != null) {
            for (i in 0 until accountsArray.length()) {
                val obj = accountsArray.optJSONObject(i) ?: continue
                val displayName = obj.optString("displayName").trim()
                if (displayName.isEmpty()) continue
                val startUrl = obj.optStringOrNull("startUrl")?.let { raw ->
                    StartUrlNormalizer.normalize(raw).getOrNull()
                }
                val group = obj.optStringOrNull("group")?.trim()?.takeIf { it.isNotEmpty() }
                val note = obj.optStringOrNull("note")?.trim()?.takeIf { it.isNotEmpty() }
                val sortOrder = obj.optInt("sortOrder", i)
                parsedAccounts.add(
                    sortOrder to BackupAccountEntry(
                        displayName = displayName,
                        startUrl = startUrl,
                        group = group,
                        note = note,
                    ),
                )
            }
        }

        val orderedAccounts = parsedAccounts
            .sortedBy { it.first }
            .map { it.second }

        if (orderedAccounts.isEmpty() && savedList.isEmpty()) {
            return Result.failure(InvalidBackupException(BackupDecodeError.EmptyBackup))
        }

        return Result.success(
            AccountBackupData(
                globalStartUrl = normalizedGlobal ?: savedList.firstOrNull(),
                savedStartUrls = savedList,
                accounts = orderedAccounts,
            ),
        )
    }

    fun toAccounts(entries: List<BackupAccountEntry>): List<Account> =
        entries.mapIndexed { index, entry ->
            Account(
                id = "acc_%02d".format(index + 1),
                displayName = entry.displayName,
                startUrl = entry.startUrl,
                lastUrl = null,
                sortOrder = index,
                group = entry.group,
                note = entry.note,
            )
        }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }
}
