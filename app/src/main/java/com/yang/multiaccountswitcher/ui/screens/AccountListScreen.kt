package com.yang.multiaccountswitcher.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AppSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountListScreen(
    settings: AppSettings,
    onOpenAccount: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onEditAccount: (accountId: String, newName: String, startUrlOverride: String?) -> String?,
    modifier: Modifier = Modifier,
) {
    var editingAccount by remember { mutableStateOf<Account?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("多帳號切換") },
                actions = {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("settings_button"),
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "設定")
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (settings.globalStartUrl.isNullOrBlank()) {
                item(key = "missing_url_banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenSettings),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "尚未設定全域起始網址",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = "點此或右上角「設定」輸入你要登入的服務網址，即可開始使用。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = settings.accounts,
                key = { _, account -> account.id },
            ) { index, account ->
                val effectiveUrl = account.startUrl?.takeIf { it.isNotBlank() }
                    ?: settings.globalStartUrl
                val subtitle = account.lastUrl?.takeIf { it.isNotBlank() }
                    ?: effectiveUrl
                    ?: "尚未設定起始網址"

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_card_${account.id}")
                        .clickable { onOpenAccount(account.id) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = account.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onMoveUp(account.id) },
                            enabled = index > 0,
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowUp,
                                contentDescription = "上移 ${account.displayName}",
                            )
                        }
                        IconButton(
                            onClick = { onMoveDown(account.id) },
                            enabled = index < settings.accounts.lastIndex,
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "下移 ${account.displayName}",
                            )
                        }
                        IconButton(
                            onClick = { editingAccount = account },
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "編輯 ${account.displayName}",
                            )
                        }
                    }
                }
            }
        }
    }

    editingAccount?.let { account ->
        AccountEditDialog(
            account = account,
            onDismiss = { editingAccount = null },
            onSave = { newName, urlOverride ->
                val error = onEditAccount(account.id, newName, urlOverride)
                if (error == null) {
                    editingAccount = null
                }
                error
            },
        )
    }
}

@Composable
private fun AccountEditDialog(
    account: Account,
    onDismiss: () -> Unit,
    onSave: (name: String, urlOverride: String?) -> String?,
) {
    var nameText by remember(account.id) { mutableStateOf(account.displayName) }
    var urlText by remember(account.id) { mutableStateOf(account.startUrl.orEmpty()) }
    var errorText by remember(account.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("編輯帳號") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        errorText = null
                    },
                    label = { Text("帳號名稱") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        errorText = null
                    },
                    label = { Text("專屬起始網址（選填）") },
                    placeholder = { Text("留空則使用全域網址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    errorText = onSave(nameText, urlText.ifBlank { null })
                },
            ) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}
