package com.yang.multiaccountswitcher

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yang.multiaccountswitcher.data.DataStoreAccountRepository
import com.yang.multiaccountswitcher.data.DownloadHistoryStore
import com.yang.multiaccountswitcher.ui.AppViewModel
import com.yang.multiaccountswitcher.ui.UiText
import com.yang.multiaccountswitcher.ui.components.AppUpdateDialog
import com.yang.multiaccountswitcher.ui.screens.AccountListScreen
import com.yang.multiaccountswitcher.ui.screens.BrowserScreen
import com.yang.multiaccountswitcher.ui.screens.DownloadsScreen
import com.yang.multiaccountswitcher.ui.screens.SettingsScreen
import com.yang.multiaccountswitcher.ui.screens.UnsupportedScreen
import com.yang.multiaccountswitcher.ui.theme.MultiAccountTheme
import com.yang.multiaccountswitcher.updater.AppUpdateManager
import com.yang.multiaccountswitcher.updater.UpdateUiState
import com.yang.multiaccountswitcher.web.DownloadHelper
import com.yang.multiaccountswitcher.web.DownloadStatusResult
import com.yang.multiaccountswitcher.web.ProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object AppInfo {
    const val DISPLAY_NAME: String = "Multi-Account Switcher"
}

private val Context.appDataStore by preferencesDataStore(name = "multi_account_prefs")

class MainActivity : AppCompatActivity() {
    private var appViewModelRef: AppViewModel? = null

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == TRIM_MEMORY_RUNNING_LOW ||
            level == TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= TRIM_MEMORY_MODERATE
        ) {
            appViewModelRef?.trimBackgroundWebViews()
        }
    }

    override fun onDestroy() {
        appViewModelRef?.webViewPool?.clearAll()
        appViewModelRef = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val appContext = applicationContext
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val savedStateHandle: SavedStateHandle = extras.createSavedStateHandle()
                return AppViewModel(
                    repository = DataStoreAccountRepository(
                        dataStore = appContext.appDataStore,
                        defaultNameProvider = { index -> getString(R.string.account_default_name, index) },
                    ),
                    profileManager = ProfileManager(),
                    savedStateHandle = savedStateHandle,
                    downloadHistoryStore = DownloadHistoryStore(
                        dataStore = appContext.appDataStore,
                        interruptedMessageProvider = { getString(R.string.downloads_status_interrupted) },
                    ),
                ) as T
            }
        }

        setContent {
            val vm: AppViewModel = viewModel(factory = factory)
            appViewModelRef = vm
            val state by vm.uiState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val updateManager = remember(appContext) { AppUpdateManager(appContext) }
            val updateState by updateManager.uiState.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            var isUnlocked by remember { mutableStateOf(false) }
            var appLockUnavailable by remember { mutableStateOf(false) }
            var lastBackgroundAt by remember { mutableLongStateOf(0L) }

            LaunchedEffect(state.settings.appLockEnabled) {
                if (state.settings.appLockEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    appLockUnavailable = false
                }
            }

            fun triggerAppUnlock() {
                val authenticator = BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                val canAuth = BiometricManager.from(this@MainActivity).canAuthenticate(authenticator)
                if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                    appLockUnavailable = true
                    return
                }
                appLockUnavailable = false
                val prompt = BiometricPrompt(
                    this@MainActivity,
                    ContextCompat.getMainExecutor(this@MainActivity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            isUnlocked = true
                            appLockUnavailable = false
                        }
                    },
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(getString(R.string.app_lock_prompt_title))
                    .setSubtitle(getString(R.string.app_lock_prompt_subtitle))
                    .setAllowedAuthenticators(authenticator)
                    .build()
                prompt.authenticate(info)
            }

            DisposableEffect(lifecycleOwner, state.settings.appLockEnabled) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            lastBackgroundAt = SystemClock.elapsedRealtime()
                        }
                        Lifecycle.Event.ON_START -> {
                            if (state.settings.appLockEnabled &&
                                lastBackgroundAt > 0L &&
                                SystemClock.elapsedRealtime() - lastBackgroundAt > APP_LOCK_TIMEOUT_MS
                            ) {
                                isUnlocked = false
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(state.isLoading, state.settings.appLockEnabled, isUnlocked) {
                if (!state.isLoading && state.settings.appLockEnabled && !isUnlocked) {
                    triggerAppUnlock()
                }
            }

            LaunchedEffect(Unit) {
                updateManager.checkForUpdates(isManual = false)
            }

            val downloads by vm.downloads.collectAsStateWithLifecycle()
            val activeDownloadCount = downloads.count {
                it.status == com.yang.multiaccountswitcher.ui.DownloadItemStatus.IN_PROGRESS
            }

            val isAppLocked = state.settings.appLockEnabled && !isUnlocked

            LaunchedEffect(lifecycleOwner, state.showDownloads) {
                if (!state.showDownloads) return@LaunchedEffect
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        val ids = vm.trackedDownloadIdsSnapshot()
                        if (ids.isNotEmpty()) {
                            val progress = withContext(Dispatchers.IO) {
                                DownloadHelper.queryActiveDownloads(context, ids)
                            }
                            vm.applySystemDownloadProgress(progress)
                        }
                        delay(600L)
                    }
                }
            }

            DisposableEffect(context, vm) {
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                        val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                        if (downloadId <= 0L || !vm.consumeTrackedDownload(downloadId)) return
                        when (val status = DownloadHelper.queryCompletedDownload(context, downloadId)) {
                            is DownloadStatusResult.Success -> {
                                vm.markSystemDownloadCompleted(
                                    downloadId = downloadId,
                                    filename = status.filename,
                                    uri = status.uri,
                                    mimeType = status.mimeType,
                                )
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.downloads_toast_completed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            is DownloadStatusResult.Failed -> {
                                vm.markDownloadFailed(
                                    id = "dm:$downloadId",
                                    filename = status.filename,
                                    errorMessage = status.reason,
                                )
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.browser_download_failed, status.reason),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            null -> Unit
                        }
                    }
                }
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                    ContextCompat.RECEIVER_EXPORTED,
                )
                onDispose {
                    runCatching { context.unregisterReceiver(receiver) }
                }
            }

            LaunchedEffect(state.message, state.messageAction) {
                val msg = state.message ?: return@LaunchedEffect
                val action = state.messageAction
                val result = snackbarHostState.showSnackbar(
                    message = msg.asString(context),
                    actionLabel = action?.label?.asString(context),
                    duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                val onAction = action?.onAction
                vm.dismissMessage()
                if (result == SnackbarResult.ActionPerformed && onAction != null) {
                    scope.launch { onAction() }
                }
            }

            MultiAccountTheme {
                Scaffold(
                    contentWindowInsets = WindowInsets(0),
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.navigationBarsPadding(),
                        )
                    },
                ) { _ ->
                    Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        !state.isMultiProfileSupported -> {
                            UnsupportedScreen(modifier = Modifier.systemBarsPadding())
                        }

                        state.isLoading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .systemBarsPadding(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        isAppLocked -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .systemBarsPadding()
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.app_lock_screen_title),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (appLockUnavailable) {
                                        Text(
                                            text = stringResource(R.string.app_lock_unavailable_message),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                    Button(onClick = ::triggerAppUnlock) {
                                        Text(stringResource(R.string.app_lock_unlock_button))
                                    }
                                    if (appLockUnavailable) {
                                        OutlinedButton(
                                            onClick = {
                                                runCatching {
                                                    startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                                                }
                                            },
                                        ) {
                                            Text(stringResource(R.string.app_lock_open_security_settings))
                                        }
                                    }
                                }
                            }
                        }

                        state.showSettings -> {
                            SettingsScreen(
                                currentGlobalStartUrl = state.settings.globalStartUrl,
                                savedStartUrls = state.settings.savedStartUrls,
                                onBack = vm::closeSettings,
                                onSaveGlobalStartUrl = vm::updateGlobalStartUrl,
                                onAddSavedStartUrl = vm::addSavedStartUrl,
                                onRemoveSavedStartUrl = vm::removeSavedStartUrl,
                                onExportSettingsJson = vm::exportSettingsJson,
                                onImportSettings = vm::importSettings,
                                maxCachedWebViews = state.settings.maxCachedWebViews,
                                onMaxCachedWebViewsChange = vm::updateMaxCachedWebViews,
                                appLockEnabled = state.settings.appLockEnabled,
                                onAppLockEnabledChange = { enabled ->
                                    if (enabled) isUnlocked = true
                                    vm.updateAppLockEnabled(enabled)
                                },
                                onMessage = vm::showMessage,
                                isCheckingUpdate = updateState is UpdateUiState.Checking,
                                onCheckForUpdates = {
                                    scope.launch {
                                        updateManager.checkForUpdates(isManual = true)
                                    }
                                },
                            )
                        }

                        state.activeAccount != null -> {
                            val account = state.activeAccount!!
                            BrowserScreen(
                                account = account,
                                allAccounts = state.settings.accounts,
                                warmAccountIds = state.warmAccountIds,
                                startUrl = vm.effectiveStartUrl(account),
                                profileManager = vm.profileManager,
                                webViewPool = vm.webViewPool,
                                onSwitchAccount = vm::openAccount,
                                onBackToList = vm::backToList,
                                onOpenSettings = vm::openSettings,
                                onOpenDownloads = vm::openDownloads,
                                activeDownloadCount = activeDownloadCount,
                                onUpdateLastUrl = { url -> vm.updateLastUrl(account.id, url) },
                                onClearAccountData = { activeWebView, onCompleted ->
                                    vm.clearAccountData(account.id, activeWebView, onCompleted)
                                },
                                onDownloadEnqueued = vm::trackDownload,
                                onBlobProgress = vm::updateBlobDownloadProgress,
                                onBlobCompleted = { requestId, saved ->
                                    vm.markDownloadCompleted("blob:$requestId", saved)
                                },
                                onDataDownloadCompleted = { saved ->
                                    vm.markDownloadCompleted("data:${java.util.UUID.randomUUID()}", saved)
                                },
                                onBlobFailed = { requestId, filename, reason ->
                                    vm.markDownloadFailed("blob:$requestId", filename, reason)
                                },
                                onMessageWithAction = vm::showMessageWithAction,
                                onMessage = vm::showMessage,
                            )
                        }

                        else -> {
                            AccountListScreen(
                                settings = state.settings,
                                warmAccountIds = state.warmAccountIds,
                                onOpenAccount = vm::openAccount,
                                onOpenSettings = vm::openSettings,
                                onReorderAccounts = vm::reorderAccounts,
                                onEditAccount = vm::renameAndEditAccount,
                                onAddAccount = vm::addAccount,
                                onClearAccountData = { accountId ->
                                    vm.clearAccountData(accountId, activeWebView = null, onCompleted = {})
                                },
                                onDeleteAccount = vm::deleteAccount,
                            )
                        }
                    }

                    if (state.isMultiProfileSupported && !state.isLoading && !isAppLocked && state.showDownloads) {
                        BackHandler { vm.closeDownloads() }
                        DownloadsScreen(
                            downloads = downloads,
                            onBack = vm::closeDownloads,
                            onOpenFile = { record ->
                                val uri = record.uri ?: return@DownloadsScreen
                                if (!DownloadHelper.openDownloadedFile(context, uri, record.mimeType, record.filename)) {
                                    vm.showMessage(UiText.Resource(R.string.browser_download_open_failed))
                                }
                            },
                            onOpenFolder = {
                                val opened = runCatching {
                                    startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                                    true
                                }.getOrDefault(false)
                                if (!opened) {
                                    vm.showMessage(UiText.Resource(R.string.downloads_open_folder_failed))
                                }
                            },
                            onClearFinished = vm::clearFinishedDownloads,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    }
                }

                AppUpdateDialog(
                    state = updateState,
                    onStartDownload = { apkUrl ->
                        scope.launch { updateManager.downloadApk(apkUrl) }
                    },
                    onInstall = { apkFile ->
                        updateManager.installApk(apkFile)
                    },
                    onDismiss = updateManager::dismissUpdate,
                )
            }
        }
    }
}

private const val APP_LOCK_TIMEOUT_MS = 3 * 60 * 1000L
