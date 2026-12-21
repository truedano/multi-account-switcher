package com.yang.multiaccountswitcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AppSettings
import com.yang.multiaccountswitcher.ui.theme.WarmGreen
import com.yang.multiaccountswitcher.ui.theme.accountBadgeColor
import com.yang.multiaccountswitcher.ui.theme.compactUrlLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountListScreen(
    settings: AppSettings,
    warmAccountIds: Set<String> = emptySet(),
    onOpenAccount: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onEditAccount: (accountId: String, newName: String, startUrlOverride: String?, group: String?) -> String?,
    onAddAccount: (name: String?, startUrlOverride: String?, group: String?) -> String? = { _, _, _ -> null },
    onDeleteAccount: (accountId: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var editingAccount by remember { mutableStateOf<Account?>(null) }
    var deletingAccount by remember { mutableStateOf<Account?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedGroup by remember { mutableStateOf<String?>(null) }

    val availableGroups = remember(settings.accounts) {
        settings.accounts.mapNotNull { it.group?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .distinct()
            .sorted()
    }
    val effectiveSelectedGroup = selectedGroup?.takeIf { it in availableGroups }
    val visibleAccounts = remember(settings.accounts, effectiveSelectedGroup) {
        if (effectiveSelectedGroup == null) settings.accounts
        else settings.accounts.filter { it.group?.trim() == effectiveSelectedGroup }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "多帳號切換",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "共 ${settings.accounts.size} 個帳號 · 已快取 ${warmAccountIds.size} 個",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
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
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, contentDescription = "新增帳號")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (settings.globalStartUrl.isNullOrBlank()) {
                item(key = "missing_url_banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenSettings),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "尚未設定全域起始網址",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = "點此或右上角「設定」輸入要登入的服務網址，即可開始使用。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            if (availableGroups.isNotEmpty()) {
                item(key = "group_filter_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = effectiveSelectedGroup == null,
                            onClick = { selectedGroup = null },
                            label = { Text("全部 (${settings.accounts.size})") },
                        )
                        availableGroups.forEach { groupName ->
                            val count = settings.accounts.count { it.group?.trim() == groupName }
                            FilterChip(
                                selected = effectiveSelectedGroup == groupName,
                                onClick = { selectedGroup = groupName },
                                label = { Text("$groupName ($count)") },
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = visibleAccounts,
                key = { _, account -> account.id },
            ) { index, account ->
                val effectiveUrl = account.startUrl?.takeIf { it.isNotBlank() }
                    ?: settings.globalStartUrl
                val urlPart = compactUrlLabel(account.lastUrl?.takeIf { it.isNotBlank() } ?: effectiveUrl)
                val subtitle = if (!account.group.isNullOrBlank() && effectiveSelectedGroup == null) {
                    "${account.group} · $urlPart"
                } else {
                    urlPart
                }
                val globalIndex = settings.accounts.indexOfFirst { it.id == account.id }
                val isWarm = account.id in warmAccountIds
                val badgeColor = accountBadgeColor(account.id)
                val badgeText = account.displayName.trim().take(1).ifEmpty { "#" }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_card_${account.id}")
                        .clickable { onOpenAccount(account.id) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(42.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = badgeText,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (isWarm) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surface)
                                        .padding(2.dp)
                                        .clip(CircleShape)
                                        .background(WarmGreen),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = account.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (isWarm) {
                                    Text(
                                        text = "秒切",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarmGreen,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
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
                            enabled = globalIndex > 0,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowUp,
                                contentDescription = "上移 ${account.displayName}",
                            )
                        }
                        IconButton(
                            onClick = { onMoveDown(account.id) },
                            enabled = globalIndex in 0 until settings.accounts.lastIndex,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "下移 ${account.displayName}",
                            )
                        }
                        IconButton(
                            onClick = { editingAccount = account },
                            modifier = Modifier.size(36.dp),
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

    if (showAddDialog) {
        AccountAddDialog(
            nextLabel = "帳號 ${settings.accounts.size + 1}",
            savedStartUrls = settings.savedStartUrls,
            existingGroups = availableGroups,
            onDismiss = { showAddDialog = false },
            onAdd = { name, url, group ->
                val error = onAddAccount(name, url, group)
                if (error == null) showAddDialog = false
                error
            },
        )
    }

    editingAccount?.let { account ->
        AccountEditDialog(
            account = account,
            savedStartUrls = settings.savedStartUrls,
            existingGroups = availableGroups,
            onDismiss = { editingAccount = null },
            onRequestDelete = {
                editingAccount = null
                deletingAccount = account
            },
            onSave = { newName, urlOverride, group ->
                val error = onEditAccount(account.id, newName, urlOverride, group)
                if (error == null) {
                    editingAccount = null
                }
                error
            },
        )
    }

    deletingAccount?.let { account ->
        AlertDialog(
            onDismissRequest = { deletingAccount = null },
            title = { Text("刪除帳號槽位") },
            text = {
                Text("確定要刪除「${account.displayName}」這個槽位嗎？\n\n該帳號的 Cookie、儲存資料與清單項目都會一併移除，不影響其他帳號。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingAccount = null
                        onDeleteAccount(account.id)
                    },
                ) {
                    Text("確定刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingAccount = null }) {
                    Text("取消")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountAddDialog(
    nextLabel: String,
    savedStartUrls: List<String>,
    existingGroups: List<String>,
    onDismiss: () -> Unit,
    onAdd: (name: String?, urlOverride: String?, group: String?) -> String?,
) {
    var nameText by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var groupText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增帳號") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        errorText = null
                    },
                    label = { Text("帳號名稱（選填）") },
                    placeholder = { Text("留空預設為 $nextLabel") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = groupText,
                    onValueChange = {
                        groupText = it
                        errorText = null
                    },
                    label = { Text("分群（選填）") },
                    placeholder = { Text("例如 工作、生活、備用") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (existingGroups.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        existingGroups.forEach { preset ->
                            FilterChip(
                                selected = groupText == preset,
                                onClick = { groupText = if (groupText == preset) "" else preset },
                                label = { Text(preset, maxLines = 1) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        errorText = null
                    },
                    label = { Text("專屬起始網址（選填）") },
                    placeholder = { Text("留空則使用預設網址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (savedStartUrls.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        savedStartUrls.forEach { preset ->
                            FilterChip(
                                selected = urlText == preset,
                                onClick = {
                                    urlText = if (urlText == preset) "" else preset
                                    errorText = null
                                },
                                label = { Text(compactUrlLabel(preset), maxLines = 1) },
                            )
                        }
                    }
                }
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
                    errorText = onAdd(
                        nameText.ifBlank { null },
                        urlText.ifBlank { null },
                        groupText.ifBlank { null },
                    )
                },
            ) {
                Text("新增")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountEditDialog(
    account: Account,
    savedStartUrls: List<String>,
    existingGroups: List<String>,
    onDismiss: () -> Unit,
    onRequestDelete: () -> Unit,
    onSave: (name: String, urlOverride: String?, group: String?) -> String?,
) {
    var nameText by remember(account.id) { mutableStateOf(account.displayName) }
    var urlText by remember(account.id) { mutableStateOf(account.startUrl.orEmpty()) }
    var groupText by remember(account.id) { mutableStateOf(account.group.orEmpty()) }
    var errorText by remember(account.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("編輯帳號") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    value = groupText,
                    onValueChange = {
                        groupText = it
                        errorText = null
                    },
                    label = { Text("分群（選填）") },
                    placeholder = { Text("例如 工作、生活、備用") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (existingGroups.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        existingGroups.forEach { preset ->
                            FilterChip(
                                selected = groupText == preset,
                                onClick = { groupText = if (groupText == preset) "" else preset },
                                label = { Text(preset, maxLines = 1) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        errorText = null
                    },
                    label = { Text("專屬起始網址（選填）") },
                    placeholder = { Text("留空則使用預設網址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (savedStartUrls.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        savedStartUrls.forEach { preset ->
                            FilterChip(
                                selected = urlText == preset,
                                onClick = {
                                    urlText = if (urlText == preset) "" else preset
                                    errorText = null
                                },
                                label = { Text(compactUrlLabel(preset), maxLines = 1) },
                            )
                        }
                    }
                }
                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(onClick = onRequestDelete) {
                    Text("刪除此帳號槽位", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    errorText = onSave(
                        nameText,
                        urlText.ifBlank { null },
                        groupText.ifBlank { null },
                    )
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
