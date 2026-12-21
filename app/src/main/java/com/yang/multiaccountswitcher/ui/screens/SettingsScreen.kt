package com.yang.multiaccountswitcher.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentGlobalStartUrl: String?,
    onBack: () -> Unit,
    onSaveGlobalStartUrl: (String) -> String?,
    modifier: Modifier = Modifier,
) {
    var urlInput by remember(currentGlobalStartUrl) {
        mutableStateOf(currentGlobalStartUrl.orEmpty())
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("設定") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    errorText = null
                },
                label = { Text("全域服務起始網址") },
                placeholder = { Text("例如 example.com 或 https://example.com") },
                isError = errorText != null,
                supportingText = {
                    if (errorText != null) {
                        Text(errorText.orEmpty())
                    } else {
                        Text("更新全域網址後，未覆寫專屬網址的帳號會重置最後停留網址。")
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = { errorText = onSaveGlobalStartUrl(urlInput) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("儲存設定")
            }

            Text(
                text = "隱私與隔離說明",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "• 每個帳號使用獨立的 AndroidX WebKit Profile，Cookie、localStorage、IndexedDB 與快取互相隔離。\n" +
                    "• 本 App 已停用系統備份（allowBackup=false），不會將登入狀態傳出裝置。\n" +
                    "• 檔案下載會帶入該帳號目前的 Cookie 交給系統 DownloadManager；若目標網站採 POST 或額外驗證 token 下載，可能無法直接下載成功。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
