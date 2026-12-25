package com.yang.multiaccountswitcher.data

import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yang.multiaccountswitcher.ui.DownloadItemStatus
import com.yang.multiaccountswitcher.ui.DownloadRecord
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

class DownloadHistoryStore(
    private val dataStore: DataStore<Preferences>,
    private val interruptedMessageProvider: () -> String = { "Interrupted" },
) {
    suspend fun load(): List<DownloadRecord> {
        val raw = dataStore.data.first()[KEY_DOWNLOAD_HISTORY_JSON]
        return decode(raw, interruptedMessageProvider())
    }

    suspend fun save(records: List<DownloadRecord>) {
        val encoded = encode(records.take(MAX_RECORDS))
        dataStore.edit { prefs ->
            prefs[KEY_DOWNLOAD_HISTORY_JSON] = encoded
        }
    }

    companion object {
        const val MAX_RECORDS = 50
        private val KEY_DOWNLOAD_HISTORY_JSON = stringPreferencesKey("download_history_json")

        fun encode(records: List<DownloadRecord>): String {
            val array = JSONArray()
            for (record in records.take(MAX_RECORDS)) {
                val obj = JSONObject()
                obj.put("id", record.id)
                obj.put("filename", record.filename)
                obj.put("status", record.status.name)
                obj.put("bytesDownloaded", record.bytesDownloaded)
                obj.put("totalBytes", record.totalBytes)
                val safeUri = record.uri?.takeIf { it.scheme.equals("content", ignoreCase = true) }
                obj.put("uri", safeUri?.toString() ?: JSONObject.NULL)
                obj.put("mimeType", record.mimeType ?: JSONObject.NULL)
                obj.put("errorMessage", record.errorMessage ?: JSONObject.NULL)
                obj.put("updatedAtMillis", record.updatedAtMillis)
                array.put(obj)
            }
            return array.toString()
        }

        fun decode(rawJson: String?, interruptedMessage: String): List<DownloadRecord> {
            if (rawJson.isNullOrBlank()) return emptyList()
            return try {
                val array = JSONArray(rawJson)
                buildList {
                    for (i in 0 until minOf(array.length(), MAX_RECORDS)) {
                        val obj = array.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        val filename = obj.optString("filename").takeIf { it.isNotBlank() } ?: continue
                        val rawStatus = runCatching {
                            DownloadItemStatus.valueOf(obj.optString("status"))
                        }.getOrDefault(DownloadItemStatus.FAILED)
                        val isSystemDownload = id.startsWith("dm:")
                        val status = if (rawStatus == DownloadItemStatus.IN_PROGRESS && !isSystemDownload) {
                            DownloadItemStatus.FAILED
                        } else {
                            rawStatus
                        }
                        val errorMessage = if (rawStatus == DownloadItemStatus.IN_PROGRESS && !isSystemDownload) {
                            interruptedMessage
                        } else {
                            obj.optStringOrNull("errorMessage")
                        }
                        val parsedUri = obj.optStringOrNull("uri")?.let { uriStr ->
                            runCatching { Uri.parse(uriStr) }
                                .getOrNull()
                                ?.takeIf { it.scheme.equals("content", ignoreCase = true) }
                        }
                        add(
                            DownloadRecord(
                                id = id,
                                filename = filename,
                                status = status,
                                bytesDownloaded = obj.optLong("bytesDownloaded", 0L).coerceAtLeast(0L),
                                totalBytes = obj.optLong("totalBytes", -1L),
                                uri = parsedUri,
                                mimeType = obj.optStringOrNull("mimeType"),
                                errorMessage = errorMessage,
                                updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
                            ),
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun JSONObject.optStringOrNull(key: String): String? {
            if (!has(key) || isNull(key)) return null
            return optString(key).takeIf { it.isNotBlank() }
        }
    }
}
