package com.yang.multiaccountswitcher.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yang.multiaccountswitcher.R
import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.domain.UrlAction
import com.yang.multiaccountswitcher.domain.UrlBlockReason
import com.yang.multiaccountswitcher.domain.UrlPolicy
import com.yang.multiaccountswitcher.ui.UiText
import com.yang.multiaccountswitcher.ui.theme.AppTheme
import com.yang.multiaccountswitcher.ui.theme.WarmGreen
import com.yang.multiaccountswitcher.ui.theme.accountBadgeColor
import com.yang.multiaccountswitcher.ui.theme.compactUrlLabel
import com.yang.multiaccountswitcher.web.DownloadHelper
import com.yang.multiaccountswitcher.web.ExternalLinkHandler
import com.yang.multiaccountswitcher.web.ExternalOpenFailure
import com.yang.multiaccountswitcher.web.ExternalOpenResult
import com.yang.multiaccountswitcher.web.ProfileManager
import com.yang.multiaccountswitcher.web.WebViewFactory
import com.yang.multiaccountswitcher.web.WebViewPool

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    account: Account,
    allAccounts: List<Account>,
    warmAccountIds: Set<String>,
    startUrl: String?,
    profileManager: ProfileManager,
    webViewPool: WebViewPool,
    onSwitchAccount: (String) -> Unit,
    onBackToList: () -> Unit,
    onOpenSettings: () -> Unit,
    onUpdateLastUrl: (String) -> Unit,
    onClearAccountData: (activeWebView: WebView?, onCompleted: () -> Unit) -> Unit,
    onMessage: (UiText) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var webViewRef by remember(account.id) { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(account.id) {
        mutableStateOf(account.lastUrl?.takeIf { it.isNotBlank() } ?: startUrl.orEmpty())
    }
    var progress by remember(account.id) { mutableIntStateOf(0) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showAccountSwitcher by remember { mutableStateOf(false) }
    var webViewGeneration by remember(account.id) { mutableIntStateOf(0) }
    var pendingSslError by remember { mutableStateOf<Pair<SslErrorHandler, String>?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingWebPermission by remember { mutableStateOf<Pair<PermissionRequest, List<Pair<String, String>>>?>(null) }
    val blobDownloadToken = remember(account.id) { java.util.concurrent.atomic.AtomicReference<Pair<String, String?>?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val webPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grantResults ->
        val pending = pendingWebPermission
        pendingWebPermission = null
        if (pending == null) return@rememberLauncherForActivityResult
        val (request, mapping) = pending
        val grantedResources = mapping
            .filter { (_, androidPerm) -> grantResults[androidPerm] == true }
            .map { (webRes, _) -> webRes }
            .toTypedArray()
        if (grantedResources.isNotEmpty()) {
            request.grant(grantedResources)
        } else {
            request.deny()
        }
    }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@rememberLauncherForActivityResult

        val uris = if (result.resultCode == Activity.RESULT_OK) {
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    val initialUrl = remember(account.id, startUrl, webViewGeneration) {
        account.lastUrl?.takeIf { it.isNotBlank() } ?: startUrl
    }

    BackHandler {
        val webView = webViewRef
        if (webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            profileManager.flushCookies(account.id)
            onBackToList()
        }
    }

    DisposableEffect(lifecycleOwner, account.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                profileManager.flushCookies(account.id)
                val urlNow = webViewRef?.url
                if (UrlPolicy.isPersistableLastUrl(urlNow)) {
                    onUpdateLastUrl(urlNow.orEmpty())
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            pendingWebPermission?.first?.deny()
            pendingWebPermission = null
            profileManager.flushCookies(account.id)
            val urlNow = webViewRef?.url
            if (UrlPolicy.isPersistableLastUrl(urlNow)) {
                onUpdateLastUrl(urlNow.orEmpty())
            }
            webViewRef?.let { webView ->
                webView.webChromeClient = null
                webView.webViewClient = WebViewClient()
                webViewPool.pause(account.id)
                webViewPool.detach(account.id)
            }
            webViewRef = null
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                title = {
                    Row(
                        modifier = Modifier.clickable { showAccountSwitcher = true },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(accountBadgeColor(account.id)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = account.displayName.trim().take(1).ifEmpty { "#" },
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (account.id in warmAccountIds) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                        .padding(1.5.dp)
                                        .clip(CircleShape)
                                        .background(WarmGreen),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = account.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.browser_switch_account_cd),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = compactUrlLabel(currentUrl, fallback = stringResource(R.string.common_url_not_set)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            profileManager.flushCookies(account.id)
                            onBackToList()
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.browser_back_to_list_cd))
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (!startUrl.isNullOrBlank()) {
                                webViewRef?.loadUrl(startUrl)
                            } else {
                                onOpenSettings()
                            }
                        },
                    ) {
                        Icon(Icons.Default.Home, contentDescription = stringResource(R.string.browser_home_cd))
                    }
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.browser_reload_cd))
                    }
                    IconButton(onClick = { showClearConfirm = true }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.browser_clear_cd))
                    }
                },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (initialUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.browser_missing_url))
                        Button(onClick = onOpenSettings) {
                            Text(stringResource(R.string.browser_go_to_settings))
                        }
                    }
                }
            } else {
                key(account.id, webViewGeneration) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val cached = webViewPool.get(account.id)
                            val isNewlyCreated = cached == null
                            val webView = cached ?: WebViewFactory.create(ctx, account.id, profileManager).also {
                                it.layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                webViewPool.put(account.id, it)
                            }
                            (webView.parent as? ViewGroup)?.removeView(webView)
                            @SuppressLint("JavascriptInterface")
                            fun attachBlobBridge() {
                                webView.removeJavascriptInterface(BLOB_BRIDGE_NAME)
                                webView.addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun saveBlobData(dataUrl: String) {
                                            val pending = blobDownloadToken.getAndSet(null) ?: return
                                            val (filename, mimeType) = pending
                                            val result = DownloadHelper.saveDataUrlToDownloads(
                                                context = ctx,
                                                dataUrl = dataUrl,
                                                suggestedFilename = filename,
                                                fallbackMimeType = mimeType,
                                            )
                                            mainHandler.post {
                                                result.onSuccess { savedName ->
                                                    onMessage(UiText.Resource(R.string.browser_download_started, savedName))
                                                }.onFailure { err ->
                                                    val detail = err.message ?: ctx.getString(R.string.browser_download_unsupported)
                                                    onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                                }
                                            }
                                        }
                                    },
                                    BLOB_BRIDGE_NAME,
                                )
                            }
                            attachBlobBridge()

                            webView.webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val url = request?.url?.toString() ?: return false
                                    return handleUrlAction(
                                        context = ctx,
                                        url = url,
                                        isForMainFrame = request.isForMainFrame,
                                        targetWebView = view,
                                        onMessage = onMessage,
                                    )
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        if (UrlPolicy.isPersistableLastUrl(url)) {
                                            onUpdateLastUrl(url)
                                        }
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: SslError?,
                                ) {
                                    if (handler == null) return
                                    pendingSslError = handler to (error?.url.orEmpty())
                                }
                            }

                            webView.webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }

                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?,
                                ): Boolean {
                                    pendingFileCallback?.onReceiveValue(null)
                                    pendingFileCallback = filePathCallback

                                    val chooserIntent = try {
                                        fileChooserParams?.createIntent()
                                    } catch (_: Exception) {
                                        null
                                    }
                                    if (chooserIntent == null) {
                                        pendingFileCallback?.onReceiveValue(null)
                                        pendingFileCallback = null
                                        onMessage(UiText.Resource(R.string.browser_file_chooser_error))
                                        return false
                                    }
                                    return try {
                                        fileChooserLauncher.launch(chooserIntent)
                                        true
                                    } catch (_: Exception) {
                                        pendingFileCallback?.onReceiveValue(null)
                                        pendingFileCallback = null
                                        onMessage(UiText.Resource(R.string.browser_file_chooser_not_found))
                                        false
                                    }
                                }

                                override fun onPermissionRequest(request: PermissionRequest?) {
                                    if (request == null) return
                                    val origin = request.origin
                                    val isTrustedOrigin = origin?.scheme.equals("https", ignoreCase = true) ||
                                        origin?.host == "127.0.0.1" ||
                                        origin?.host == "localhost"
                                    if (!isTrustedOrigin) {
                                        request.deny()
                                        return
                                    }

                                    val mapping = request.resources.mapNotNull { res ->
                                        when (res) {
                                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> res to Manifest.permission.RECORD_AUDIO
                                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> res to Manifest.permission.CAMERA
                                            else -> null
                                        }
                                    }
                                    if (mapping.isEmpty()) {
                                        request.deny()
                                        return
                                    }

                                    val missingPermissions = mapping
                                        .map { it.second }
                                        .distinct()
                                        .filter {
                                            ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
                                        }
                                    if (missingPermissions.isEmpty()) {
                                        request.grant(mapping.map { it.first }.toTypedArray())
                                    } else {
                                        pendingWebPermission?.first?.deny()
                                        pendingWebPermission = request to mapping
                                        webPermissionLauncher.launch(missingPermissions.toTypedArray())
                                    }
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?,
                                ): Boolean {
                                    val transport = resultMsg?.obj as? WebView.WebViewTransport
                                        ?: return false
                                    val tempWebView = WebView(ctx).apply {
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                popupView: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val url = request?.url?.toString()
                                                if (!url.isNullOrBlank()) {
                                                    val handledExternally = handleUrlAction(
                                                        context = ctx,
                                                        url = url,
                                                        isForMainFrame = true,
                                                        targetWebView = view,
                                                        onMessage = onMessage,
                                                    )
                                                    if (!handledExternally) {
                                                        view?.loadUrl(url)
                                                    }
                                                }
                                                popupView?.destroy()
                                                return true
                                            }
                                        }
                                    }
                                    transport.webView = tempWebView
                                    resultMsg.sendToTarget()
                                    return true
                                }
                            }

                            webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                val lower = url.trim().lowercase()
                                if (lower.startsWith("data:")) {
                                    val filename = UrlPolicy.guessDownloadFilename(url, contentDisposition, mimeType)
                                    val result = DownloadHelper.saveDataUrlToDownloads(
                                        context = ctx,
                                        dataUrl = url,
                                        suggestedFilename = filename,
                                        fallbackMimeType = mimeType,
                                    )
                                    result.onSuccess { savedName ->
                                        onMessage(UiText.Resource(R.string.browser_download_started, savedName))
                                    }.onFailure { err ->
                                        val detail = err.message ?: ctx.getString(R.string.browser_download_unsupported)
                                        onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                    }
                                    return@setDownloadListener
                                }
                                if (lower.startsWith("blob:")) {
                                    val filename = UrlPolicy.guessDownloadFilename(url, contentDisposition, mimeType)
                                    blobDownloadToken.set(filename to mimeType)
                                    val escapedUrl = org.json.JSONObject.quote(url)
                                    val script = """
                                        (function() {
                                          fetch($escapedUrl)
                                            .then(function(r) { return r.blob(); })
                                            .then(function(b) {
                                              var reader = new FileReader();
                                              reader.onloadend = function() {
                                                if (reader.result) {
                                                  window.$BLOB_BRIDGE_NAME.saveBlobData(String(reader.result));
                                                }
                                              };
                                              reader.readAsDataURL(b);
                                            })
                                            .catch(function() {});
                                        })();
                                    """.trimIndent()
                                    webView.evaluateJavascript(script, null)
                                    return@setDownloadListener
                                }

                                val result = DownloadHelper.enqueue(
                                    context = ctx,
                                    accountId = account.id,
                                    profileManager = profileManager,
                                    url = url,
                                    userAgent = userAgent,
                                    contentDisposition = contentDisposition,
                                    mimeType = mimeType,
                                    referer = webView.url,
                                )
                                result.onSuccess { filename ->
                                    onMessage(UiText.Resource(R.string.browser_download_started, filename))
                                }.onFailure { err ->
                                    val detail = err.message ?: ctx.getString(R.string.browser_download_unsupported)
                                    onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                }
                            }

                            webViewRef = webView
                            if (isNewlyCreated) {
                                webView.loadUrl(initialUrl)
                            } else {
                                currentUrl = webView.url?.takeIf { it.isNotBlank() } ?: initialUrl
                                progress = if (webView.progress in 1..99) webView.progress else 100
                            }
                            webView
                        },
                    )
                }
            }
        }
    }

    if (showAccountSwitcher) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAccountSwitcher = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.browser_switcher_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.browser_switcher_cached_count, warmAccountIds.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(allAccounts, key = { it.id }) { item ->
                    val isCurrent = item.id == account.id
                    val isWarm = item.id in warmAccountIds
                    val rowShape = RoundedCornerShape(16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .then(
                                if (isCurrent) {
                                    Modifier
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), rowShape)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable {
                                showAccountSwitcher = false
                                if (!isCurrent) {
                                    onSwitchAccount(item.id)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(accountBadgeColor(item.id)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = item.displayName.trim().take(1).ifEmpty { "#" },
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (isWarm) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                        .padding(2.dp)
                                        .clip(CircleShape)
                                        .background(WarmGreen),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        val itemUrl = item.lastUrl?.takeIf { it.isNotBlank() }
                            ?: item.startUrl?.takeIf { it.isNotBlank() }
                            ?: startUrl
                        val itemUrlLabel = compactUrlLabel(itemUrl, fallback = stringResource(R.string.common_url_not_set))
                        val itemSubtitle = if (!item.group.isNullOrBlank()) {
                            "${item.group} · $itemUrlLabel"
                        } else {
                            itemUrlLabel
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (isWarm) {
                                    Text(
                                        text = stringResource(R.string.common_warm_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AppTheme.extraColors.onCachedContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(AppTheme.extraColors.cachedContainer)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = itemSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isCurrent) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = stringResource(R.string.browser_current_account_cd),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.size(20.dp))
        }
    }

    if (showClearConfirm) {
        ClearAccountDialog(
            accountName = account.displayName,
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                showClearConfirm = false
                val active = webViewRef
                webViewRef = null
                onClearAccountData(active) {
                    currentUrl = startUrl.orEmpty()
                    webViewGeneration++
                }
            },
        )
    }

    pendingSslError?.let { (handler, failingUrl) ->
        AlertDialog(
            onDismissRequest = {
                handler.cancel()
                pendingSslError = null
            },
            title = { Text(stringResource(R.string.browser_ssl_title)) },
            text = {
                Text(stringResource(R.string.browser_ssl_body, failingUrl))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        handler.proceed()
                        pendingSslError = null
                    },
                ) {
                    Text(stringResource(R.string.browser_ssl_proceed))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        handler.cancel()
                        pendingSslError = null
                    },
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
fun ClearAccountDialog(
    accountName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.clear_dialog_title)) },
        text = {
            Text(stringResource(R.string.clear_dialog_body, accountName))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.clear_dialog_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

private const val BLOB_BRIDGE_NAME = "MasBlobDownloader"

private fun handleUrlAction(
    context: android.content.Context,
    url: String,
    isForMainFrame: Boolean,
    targetWebView: WebView?,
    onMessage: (UiText) -> Unit,
): Boolean {
    return when (val action = UrlPolicy.classify(url)) {
        is UrlAction.OpenInApp -> false
        is UrlAction.OpenExternal -> {
            if (!isForMainFrame) return false
            val result = ExternalLinkHandler.openExternal(context, action.url)
            if (result is ExternalOpenResult.Failed) {
                onMessage(result.failure.toUiText())
            }
            true
        }
        is UrlAction.OpenIntentUri -> {
            if (!isForMainFrame) return false
            when (val result = ExternalLinkHandler.openIntentUri(context, action.rawUri)) {
                ExternalOpenResult.OpenedExternal -> Unit
                is ExternalOpenResult.FallbackInApp -> targetWebView?.loadUrl(result.url)
                is ExternalOpenResult.Failed -> onMessage(result.failure.toUiText())
            }
            true
        }
        is UrlAction.Block -> {
            if (!isForMainFrame) {
                // Avoid spamming snackbars or breaking embedded iframe previews (e.g. data:/about:)
                val reason = action.reason
                val isUnsafe = reason is UrlBlockReason.UnsafeScheme &&
                    reason.scheme in setOf("javascript", "file", "content")
                return isUnsafe
            }
            val reasonText = action.reason.toLocalizedString(context)
            onMessage(UiText.Resource(R.string.browser_blocked_link, reasonText))
            true
        }
    }
}

private fun ExternalOpenFailure.toUiText(): UiText = when (this) {
    ExternalOpenFailure.NoAppFound -> UiText.Resource(R.string.external_no_app)
    ExternalOpenFailure.OpenFailed -> UiText.Resource(R.string.external_open_failed)
    ExternalOpenFailure.InvalidIntent -> UiText.Resource(R.string.external_invalid_intent)
    ExternalOpenFailure.NoMatchingApp -> UiText.Resource(R.string.external_no_matching_app)
    ExternalOpenFailure.AppFailed -> UiText.Resource(R.string.external_app_failed)
}

private fun UrlBlockReason.toLocalizedString(context: android.content.Context): String = when (this) {
    UrlBlockReason.Blank -> context.getString(R.string.error_block_blank)
    UrlBlockReason.RelativeOrInvalid -> context.getString(R.string.error_block_relative)
    UrlBlockReason.InvalidScheme -> context.getString(R.string.error_block_invalid_scheme)
    is UrlBlockReason.UnsafeScheme -> context.getString(R.string.error_block_unsafe_scheme, scheme)
    UrlBlockReason.InvalidHttp -> context.getString(R.string.error_block_invalid_http)
}
