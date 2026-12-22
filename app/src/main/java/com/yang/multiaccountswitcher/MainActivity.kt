package com.yang.multiaccountswitcher

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yang.multiaccountswitcher.data.DataStoreAccountRepository
import com.yang.multiaccountswitcher.ui.AppViewModel
import com.yang.multiaccountswitcher.ui.components.AppUpdateDialog
import com.yang.multiaccountswitcher.ui.screens.AccountListScreen
import com.yang.multiaccountswitcher.ui.screens.BrowserScreen
import com.yang.multiaccountswitcher.ui.screens.SettingsScreen
import com.yang.multiaccountswitcher.ui.screens.UnsupportedScreen
import com.yang.multiaccountswitcher.ui.theme.MultiAccountTheme
import com.yang.multiaccountswitcher.updater.AppUpdateManager
import com.yang.multiaccountswitcher.updater.UpdateUiState
import com.yang.multiaccountswitcher.web.ProfileManager
import kotlinx.coroutines.launch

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

            LaunchedEffect(Unit) {
                updateManager.checkForUpdates(isManual = false)
            }

            LaunchedEffect(state.message) {
                val msg = state.message ?: return@LaunchedEffect
                snackbarHostState.showSnackbar(msg.asString(context))
                vm.dismissMessage()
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

                        state.showSettings -> {
                            SettingsScreen(
                                currentGlobalStartUrl = state.settings.globalStartUrl,
                                savedStartUrls = state.settings.savedStartUrls,
                                onBack = vm::closeSettings,
                                onSaveGlobalStartUrl = vm::updateGlobalStartUrl,
                                onAddSavedStartUrl = vm::addSavedStartUrl,
                                onRemoveSavedStartUrl = vm::removeSavedStartUrl,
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
                                onUpdateLastUrl = { url -> vm.updateLastUrl(account.id, url) },
                                onClearAccountData = { activeWebView, onCompleted ->
                                    vm.clearAccountData(account.id, activeWebView, onCompleted)
                                },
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
