package com.yang.multiaccountswitcher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.yang.multiaccountswitcher.BuildConfig
import com.yang.multiaccountswitcher.R
import com.yang.multiaccountswitcher.domain.AccountBackupCodec
import com.yang.multiaccountswitcher.domain.AccountBackupData
import com.yang.multiaccountswitcher.domain.BackupDecodeError
import com.yang.multiaccountswitcher.domain.InvalidBackupException
import com.yang.multiaccountswitcher.ui.UiText
import com.yang.multiaccountswitcher.ui.theme.compactUrlLabel
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    currentGlobalStartUrl: String?,
    savedStartUrls: List<String> = listOfNotNull(currentGlobalStartUrl),
    onBack: () -> Unit,
    onSaveGlobalStartUrl: (String) -> UiText?,
    onAddSavedStartUrl: (String) -> UiText? = onSaveGlobalStartUrl,
    onRemoveSavedStartUrl: (String) -> Unit = {},
    onExportSettingsJson: () -> String = { "" },
    onImportSettings: (AccountBackupData) -> Unit = {},
    maxCachedWebViews: Int = 3,
    onMaxCachedWebViewsChange: (Int) -> Unit = {},
    appLockEnabled: Boolean = false,
    onAppLockEnabledChange: (Boolean) -> Unit = {},
    onMessage: (UiText) -> Unit = {},
    isCheckingUpdate: Boolean = false,
    onCheckForUpdates: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var urlInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<UiText?>(null) }
    var pendingImport by remember { mutableStateOf<AccountBackupData?>(null) }
    var currentLanguageTag by remember {
        mutableStateOf(normalizeAppLanguageTag(AppCompatDelegate.getApplicationLocales().toLanguageTags()))
    }

    BackHandler(onBack = onBack)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val payload = onExportSettingsJson()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(payload.toByteArray(Charsets.UTF_8))
                        output.flush()
                    } ?: error("Failed to open output stream")
                }
            }
            result.onSuccess {
                onMessage(UiText.Resource(R.string.settings_backup_export_success))
            }.onFailure { err ->
                onMessage(
                    UiText.Resource(
                        R.string.settings_backup_export_failed,
                        err.localizedMessage ?: "Write error",
                    ),
                )
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            total += read
                            if (total > AccountBackupCodec.MAX_BACKUP_BYTES) {
                                error(context.getString(R.string.settings_backup_error_too_large))
                            }
                            out.write(buf, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    } ?: error("Failed to open input stream")
                }
            }
            val rawJson = readResult.getOrElse { err ->
                onMessage(
                    UiText.Resource(
                        R.string.settings_backup_import_failed,
                        err.localizedMessage ?: "Read error",
                    ),
                )
                return@launch
            }
            AccountBackupCodec.decode(rawJson).onSuccess { backup ->
                pendingImport = backup
            }.onFailure { err ->
                val reason = when ((err as? InvalidBackupException)?.error) {
                    BackupDecodeError.InvalidJson -> context.getString(R.string.settings_backup_error_invalid_json)
                    BackupDecodeError.UnsupportedFormat -> context.getString(R.string.settings_backup_error_format)
                    BackupDecodeError.UnsupportedVersion -> context.getString(R.string.settings_backup_error_version)
                    BackupDecodeError.TooManyAccounts -> context.getString(
                        R.string.settings_backup_error_too_many_accounts,
                        AccountBackupCodec.MAX_ACCOUNTS,
                    )
                    BackupDecodeError.EmptyBackup -> context.getString(R.string.settings_backup_error_empty)
                    null -> err.localizedMessage ?: context.getString(R.string.settings_backup_error_invalid_json)
                }
                onMessage(UiText.Resource(R.string.settings_backup_import_failed, reason))
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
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
            item(key = "language_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_language_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                    ) {
                        FlowRow(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LanguageChip(
                                label = stringResource(R.string.settings_language_system),
                                selected = currentLanguageTag.isEmpty(),
                                onClick = {
                                    currentLanguageTag = ""
                                    AppCompatDelegate.setApplicationLocales(
                                        LocaleListCompat.getEmptyLocaleList(),
                                    )
                                },
                            )
                            LanguageChip(
                                label = stringResource(R.string.settings_language_zh_hant),
                                selected = currentLanguageTag == TAG_TRADITIONAL_CHINESE,
                                onClick = {
                                    currentLanguageTag = TAG_TRADITIONAL_CHINESE
                                    AppCompatDelegate.setApplicationLocales(
                                        LocaleListCompat.forLanguageTags(TAG_TRADITIONAL_CHINESE),
                                    )
                                },
                            )
                            LanguageChip(
                                label = stringResource(R.string.settings_language_en),
                                selected = currentLanguageTag == TAG_ENGLISH,
                                onClick = {
                                    currentLanguageTag = TAG_ENGLISH
                                    AppCompatDelegate.setApplicationLocales(
                                        LocaleListCompat.forLanguageTags(TAG_ENGLISH),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            item(key = "add_url_section") {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_urls_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = {
                                    urlInput = it
                                    errorText = null
                                },
                                label = { Text(stringResource(R.string.settings_url_input_label)) },
                                placeholder = { Text(stringResource(R.string.settings_url_input_placeholder)) },
                                isError = errorText != null,
                                shape = RoundedCornerShape(12.dp),
                                supportingText = {
                                    if (errorText != null) {
                                        Text(errorText!!.asString())
                                    } else {
                                        Text(stringResource(R.string.settings_url_input_helper))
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
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_add_url_button))
                            }
                        }
                    }
                }
            }

            if (savedStartUrls.isEmpty()) {
                item(key = "empty_urls") {
                    Text(
                        text = stringResource(R.string.settings_urls_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            } else {
                items(items = savedStartUrls, key = { it }) { url ->
                    val isDefault = url == currentGlobalStartUrl
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = compactUrlLabel(url),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isDefault) {
                                        Text(
                                            text = stringResource(R.string.settings_url_default_badge),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer)
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!isDefault) {
                                TextButton(onClick = { onSaveGlobalStartUrl(url) }) {
                                    Text(stringResource(R.string.settings_url_set_default))
                                }
                            }
                            IconButton(onClick = { onRemoveSavedStartUrl(url) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.settings_url_remove_cd, url),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "performance_security_section") {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_advanced_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_cache_limit_title),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = stringResource(R.string.settings_cache_limit_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    listOf(2, 3, 4, 5).forEach { count ->
                                        LanguageChip(
                                            label = count.toString(),
                                            selected = maxCachedWebViews == count,
                                            onClick = { onMaxCachedWebViewsChange(count) },
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = stringResource(R.string.settings_app_lock_title),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_app_lock_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = appLockEnabled,
                                    onCheckedChange = { enable ->
                                        if (!enable) {
                                            onAppLockEnabledChange(false)
                                            return@Switch
                                        }
                                        val authStatus = BiometricManager.from(context).canAuthenticate(
                                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                                        )
                                        if (authStatus == BiometricManager.BIOMETRIC_SUCCESS) {
                                            onAppLockEnabledChange(true)
                                        } else {
                                            onMessage(UiText.Resource(R.string.settings_app_lock_unavailable))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "backup_section") {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_backup_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_backup_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                                        exportLauncher.launch("multi-account-settings-$stamp.json")
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp),
                                ) {
                                    Text(stringResource(R.string.settings_backup_export_button))
                                }
                                Button(
                                    onClick = {
                                        importLauncher.launch(arrayOf("application/json", "text/plain"))
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp),
                                ) {
                                    Text(stringResource(R.string.settings_backup_import_button))
                                }
                            }
                        }
                    }
                }
            }

            item(key = "privacy_note") {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_privacy_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.settings_privacy_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_app_version,
                                BuildConfig.VERSION_NAME,
                                BuildConfig.VERSION_CODE,
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        enabled = !isCheckingUpdate,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (isCheckingUpdate) R.string.update_checking
                                else R.string.update_check_button,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }

    pendingImport?.let { backup ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.settings_backup_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_backup_confirm_body,
                        backup.accounts.size,
                        backup.savedStartUrls.size,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingImport = null
                        onImportSettings(backup)
                    },
                ) {
                    Text(stringResource(R.string.settings_backup_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun LanguageChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = Color.Transparent,
        ),
        label = { Text(label) },
    )
}

private fun normalizeAppLanguageTag(tags: String): String {
    val first = tags.substringBefore(',').trim()
    return when {
        first.isEmpty() -> ""
        first.startsWith("zh", ignoreCase = true) -> TAG_TRADITIONAL_CHINESE
        first.startsWith("en", ignoreCase = true) -> TAG_ENGLISH
        else -> ""
    }
}

private const val TAG_ENGLISH = "en"
private const val TAG_TRADITIONAL_CHINESE = "zh-Hant"
