package com.yang.multiaccountswitcher.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yang.multiaccountswitcher.ui.theme.compactUrlLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentGlobalStartUrl: String?,
    savedStartUrls: List<String> = listOfNotNull(currentGlobalStartUrl),
    onBack: () -> Unit,
    onSaveGlobalStartUrl: (String) -> String?,
    onAddSavedStartUrl: (String) -> String? = onSaveGlobalStartUrl,
    onRemoveSavedStartUrl: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var urlInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("設定") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "add_url_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "常用服務起始網址",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            errorText = null
                        },
                        label = { Text("新增服務網址") },
                        placeholder = { Text("例如 muse.ai 或 https://example.com") },
                        isError = errorText != null,
                        supportingText = {
                            if (errorText != null) {
                                Text(errorText.orEmpty())
                            } else {
                                Text("可儲存多個常用網址，並指定其中一個當預設；編輯各帳號時也能一鍵套用。")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            val err = onAddSavedStartUrl(urlInput)
                            errorText = err
                            if (err == null) {
                                urlInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text(" 加入常用網址")
                    }
                }
            }

            if (savedStartUrls.isEmpty()) {
                item(key = "empty_urls") {
                    Text(
                        text = "尚未加入任何常用網址。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(items = savedStartUrls, key = { it }) { url ->
                    val isDefault = url == currentGlobalStartUrl
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDefault) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = compactUrlLabel(url),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isDefault) {
                                Text(
                                    text = "預設",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            } else {
                                TextButton(onClick = { onSaveGlobalStartUrl(url) }) {
                                    Text("設為預設")
                                }
                            }
                            IconButton(onClick = { onRemoveSavedStartUrl(url) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "移除 $url",
                                )
                            }
                        }
                    }
                }
            }

            item(key = "privacy_note") {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "隱私與隔離說明",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "• 每個帳號使用獨立的 AndroidX WebKit Profile，Cookie、localStorage、IndexedDB 與快取互相隔離。\n" +
                            "• 本 App 已停用系統備份（allowBackup=false），不會將登入狀態傳出裝置。\n" +
                            "• 變更「預設」網址後，未覆寫專屬網址的帳號會重置最後停留網址。\n" +
                            "• 檔案下載會帶入該帳號目前的 Cookie 交給系統 DownloadManager；若目標網站採 POST 或額外驗證 token 下載，可能無法直接下載成功。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
