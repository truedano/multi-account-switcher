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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.yang.multiaccountswitcher.web.BlobDownloadStream
import com.yang.multiaccountswitcher.web.DownloadHelper
import com.yang.multiaccountswitcher.web.ExternalLinkHandler
import com.yang.multiaccountswitcher.web.ExternalOpenFailure
import com.yang.multiaccountswitcher.web.ExternalOpenResult
import com.yang.multiaccountswitcher.web.ProfileManager
import com.yang.multiaccountswitcher.web.SavedDownload
import com.yang.multiaccountswitcher.web.WebViewFactory
import com.yang.multiaccountswitcher.web.WebViewPool
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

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
    onOpenDownloads: () -> Unit = {},
    activeDownloadCount: Int = 0,
    onUpdateLastUrl: (String) -> Unit,
    onClearAccountData: (activeWebView: WebView?, onCompleted: () -> Unit) -> Unit,
    onDownloadEnqueued: (Long, String?) -> Unit,
    onBlobProgress: (requestId: String, filename: String, bytesDownloaded: Long, totalBytes: Long) -> Unit = { _, _, _, _ -> },
    onBlobCompleted: (requestId: String, saved: SavedDownload) -> Unit = { _, _ -> },
    onDataDownloadCompleted: (saved: SavedDownload) -> Unit = {},
    onBlobFailed: (requestId: String, filename: String, reason: String) -> Unit = { _, _, _ -> },
    onMessageWithAction: (UiText, UiText, () -> Unit) -> Unit,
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
    var showMoreMenu by remember { mutableStateOf(false) }
    var isDesktopMode by remember(account.id) { mutableStateOf(false) }
    var defaultUserAgent by remember(account.id) { mutableStateOf<String?>(null) }
    var webViewGeneration by remember(account.id) { mutableIntStateOf(0) }
    var lastNotifiedSslErrorUrl by remember(account.id) { mutableStateOf<String?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingWebPermission by remember(account.id) { mutableStateOf<Pair<PermissionRequest, List<Pair<String, String>>>?>(null) }
    var pendingPermissionDialog by remember(account.id) { mutableStateOf<Pair<PermissionRequest, List<Pair<String, String>>>?>(null) }
    val grantedSessionMediaOrigins = remember(account.id) { mutableSetOf<Pair<String, String>>() }
    var pendingDownloadAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val pendingBlobDownloads = remember(account.id) { ConcurrentHashMap<String, Pair<String, String?>>() }
    val activeBlobStreams = remember(account.id) { ConcurrentHashMap<String, BlobDownloadStream>() }
    val lastBlobProgressAt = remember(account.id) { ConcurrentHashMap<String, Long>() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingDownloadAction
        pendingDownloadAction = null
        if (granted) {
            action?.invoke()
        } else {
            onMessage(UiText.Resource(R.string.browser_download_permission_denied))
        }
    }

    val webPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val pending = pendingWebPermission
        pendingWebPermission = null
        if (pending == null) return@rememberLauncherForActivityResult
        val (request, mapping) = pending
        val originKey = normalizeOriginKey(request.origin)
        val grantedResources = mapping
            .filter { (_, androidPerm) ->
                ContextCompat.checkSelfPermission(context, androidPerm) == PackageManager.PERMISSION_GRANTED
            }
            .map { (webRes, _) -> webRes }
            .toTypedArray()
        mapping.forEach { (webRes, androidPerm) ->
            val key = originKey to webRes
            if (ContextCompat.checkSelfPermission(context, androidPerm) == PackageManager.PERMISSION_GRANTED) {
                grantedSessionMediaOrigins.add(key)
            } else {
                grantedSessionMediaOrigins.remove(key)
            }
        }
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
            pendingPermissionDialog?.first?.deny()
            pendingPermissionDialog = null
            pendingWebPermission?.first?.deny()
            pendingWebPermission = null
            pendingDownloadAction = null
            pendingBlobDownloads.clear()
            activeBlobStreams.forEach { (id, stream) ->
                stream.abort()
                onBlobFailed(id, stream.filename, context.getString(R.string.download_error_unknown))
            }
            activeBlobStreams.clear()
            lastBlobProgressAt.clear()
            profileManager.flushCookies(account.id)
            val urlNow = webViewRef?.url
            if (UrlPolicy.isPersistableLastUrl(urlNow)) {
                onUpdateLastUrl(urlNow.orEmpty())
            }
            webViewRef?.let { webView ->
                webView.setDownloadListener(null)
                webView.removeJavascriptInterface(BLOB_BRIDGE_NAME)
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
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.browser_more_cd))
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (isDesktopMode) R.string.browser_menu_mobile_site
                                            else R.string.browser_menu_desktop_site,
                                        ),
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    val webView = webViewRef ?: return@DropdownMenuItem
                                    val nextDesktop = !isDesktopMode
                                    if (defaultUserAgent == null) {
                                        defaultUserAgent = webView.settings.userAgentString
                                    }
                                    webView.settings.apply {
                                        userAgentString = if (nextDesktop) DESKTOP_USER_AGENT else defaultUserAgent
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                    }
                                    isDesktopMode = nextDesktop
                                    webView.reload()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (activeDownloadCount > 0) {
                                            stringResource(R.string.browser_menu_downloads_active, activeDownloadCount)
                                        } else {
                                            stringResource(R.string.browser_menu_downloads)
                                        },
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onOpenDownloads()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.browser_menu_open_external)) },
                                onClick = {
                                    showMoreMenu = false
                                    val targetUrl = webViewRef?.url?.takeIf { it.isNotBlank() } ?: currentUrl
                                    if (!UrlPolicy.isPersistableLastUrl(targetUrl)) {
                                        onMessage(UiText.Resource(R.string.browser_open_external_invalid))
                                        return@DropdownMenuItem
                                    }
                                    val result = ExternalLinkHandler.openExternal(context, targetUrl)
                                    if (result is ExternalOpenResult.Failed) {
                                        onMessage(result.failure.toUiText())
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.browser_clear_cd),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showClearConfirm = true
                                },
                            )
                        }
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
                            fun notifySavedDownload(saved: SavedDownload) {
                                onMessageWithAction(
                                    UiText.Resource(R.string.browser_download_completed, saved.filename),
                                    UiText.Resource(R.string.browser_download_open),
                                ) {
                                    if (!DownloadHelper.openDownloadedFile(ctx, saved.uri, saved.mimeType, saved.filename)) {
                                        onMessage(UiText.Resource(R.string.browser_download_open_failed))
                                    }
                                }
                            }

                            fun startDownloadWithPermission(action: () -> Unit) {
                                if (DownloadHelper.hasLegacyStoragePermission(ctx)) {
                                    action()
                                } else {
                                    pendingDownloadAction = action
                                    storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                }
                            }

                            fun handleDownload(
                                targetView: WebView,
                                url: String,
                                userAgent: String?,
                                contentDisposition: String?,
                                mimeType: String?,
                            ) {
                                startDownloadWithPermission {
                                    val lower = url.trim().lowercase()
                                    if (lower.startsWith("data:")) {
                                        val suggestedName = DownloadHelper.guessFilename(url, contentDisposition, mimeType)
                                        val result = DownloadHelper.saveDataUrlToDownloads(
                                            context = ctx,
                                            dataUrl = url,
                                            suggestedFilename = suggestedName,
                                            fallbackMimeType = mimeType,
                                        )
                                        result.onSuccess { saved ->
                                            onDataDownloadCompleted(saved)
                                            android.widget.Toast.makeText(
                                                ctx,
                                                ctx.getString(R.string.downloads_toast_completed),
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }.onFailure { err ->
                                            val detail = err.message ?: ctx.getString(R.string.browser_download_unsupported)
                                            onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                        }
                                        return@startDownloadWithPermission
                                    }
                                    if (lower.startsWith("blob:")) {
                                        val filename = DownloadHelper.guessFilename(url, contentDisposition, mimeType)
                                        val requestId = UUID.randomUUID().toString()
                                        pendingBlobDownloads[requestId] = filename to mimeType
                                        onBlobProgress(requestId, filename, 0L, -1L)
                                        android.widget.Toast.makeText(
                                            ctx,
                                            ctx.getString(R.string.downloads_toast_started),
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                        val escapedUrl = org.json.JSONObject.quote(url)
                                        val escapedId = org.json.JSONObject.quote(requestId)
                                        val maxBytes = DownloadHelper.MAX_BLOB_STREAM_BYTES
                                        val chunkBytes = DownloadHelper.BLOB_CHUNK_BYTES
                                        val script = """
                                            (function() {
                                              var bridge = window.$BLOB_BRIDGE_NAME;
                                              if (!bridge) return;
                                              var url = $escapedUrl;
                                              var requestId = $escapedId;
                                              var maxBytes = $maxBytes;
                                              var chunkSize = $chunkBytes;
                                              var blobMap = window.__masBlobCache;
                                              var nameMap = window.__masBlobNames;
                                              var cachedName = nameMap ? (nameMap.get(url) || '') : '';

                                              function sendBlob(b) {
                                                if (!b) {
                                                  bridge.onBlobError(requestId, 'empty');
                                                  return;
                                                }
                                                if (b.size > maxBytes) {
                                                  bridge.onBlobError(requestId, 'too_large');
                                                  return;
                                                }
                                                if (!bridge.startBlobStream(requestId, cachedName, b.type || '', b.size)) {
                                                  return;
                                                }
                                                var offset = 0;
                                                function readNext() {
                                                  if (offset >= b.size) {
                                                    bridge.finishBlobStream(requestId);
                                                    return;
                                                  }
                                                  var slice = b.slice(offset, Math.min(offset + chunkSize, b.size));
                                                  var reader = new FileReader();
                                                  reader.onloadend = function() {
                                                    var dataUrl = reader.result ? String(reader.result) : '';
                                                    var comma = dataUrl.indexOf(',');
                                                    if (comma < 0) {
                                                      bridge.onBlobError(requestId, 'read_error');
                                                      return;
                                                    }
                                                    var base64Chunk = dataUrl.substring(comma + 1);
                                                    if (!bridge.writeBlobChunk(requestId, base64Chunk)) {
                                                      return;
                                                    }
                                                    offset += slice.size;
                                                    readNext();
                                                  };
                                                  reader.onerror = function() {
                                                    bridge.onBlobError(requestId, 'read_error');
                                                  };
                                                  reader.readAsDataURL(slice);
                                                }
                                                readNext();
                                              }

                                              var cached = blobMap ? blobMap.get(url) : null;
                                              if (cached) {
                                                sendBlob(cached);
                                                return;
                                              }

                                              function tryFetch() {
                                                fetch(url)
                                                  .then(function(r) {
                                                    if (!r.ok) throw new Error('HTTP ' + r.status);
                                                    return r.blob();
                                                  })
                                                  .then(sendBlob)
                                                  .catch(function(err) {
                                                    var msg = (err && err.message) ? String(err.message) : 'fetch_error';
                                                    bridge.onBlobError(requestId, msg);
                                                  });
                                              }

                                              try {
                                                var xhr = new XMLHttpRequest();
                                                xhr.open('GET', url, true);
                                                xhr.responseType = 'blob';
                                                xhr.onload = function() {
                                                  if ((xhr.status === 0 || (xhr.status >= 200 && xhr.status < 300)) && xhr.response) {
                                                    sendBlob(xhr.response);
                                                  } else {
                                                    tryFetch();
                                                  }
                                                };
                                                xhr.onerror = tryFetch;
                                                xhr.send();
                                              } catch (_) {
                                                tryFetch();
                                              }
                                            })();
                                        """.trimIndent()
                                        targetView.evaluateJavascript(script, null)
                                        return@startDownloadWithPermission
                                    }

                                    if (lower.startsWith("http://")) {
                                        val filename = DownloadHelper.guessFilename(url, contentDisposition, mimeType)
                                        onMessageWithAction(
                                            UiText.Resource(R.string.browser_download_http_external, filename),
                                            UiText.Resource(R.string.browser_download_open_external),
                                        ) {
                                            val openResult = ExternalLinkHandler.openExternal(ctx, url)
                                            if (openResult is ExternalOpenResult.Failed) {
                                                onMessage(openResult.failure.toUiText())
                                            }
                                        }
                                        return@startDownloadWithPermission
                                    }

                                    val result = DownloadHelper.enqueue(
                                        context = ctx,
                                        accountId = account.id,
                                        profileManager = profileManager,
                                        url = url,
                                        userAgent = userAgent,
                                        contentDisposition = contentDisposition,
                                        mimeType = mimeType,
                                        referer = targetView.url ?: webView.url,
                                    )
                                    result.onSuccess { enqueued ->
                                        onDownloadEnqueued(enqueued.downloadId, enqueued.filename)
                                        android.widget.Toast.makeText(
                                            ctx,
                                            ctx.getString(R.string.downloads_toast_started),
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }.onFailure { err ->
                                        val detail = err.message ?: ctx.getString(R.string.browser_download_unsupported)
                                        onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                    }
                                }
                            }

                            @SuppressLint("JavascriptInterface")
                            fun attachBlobBridge() {
                                webView.removeJavascriptInterface(BLOB_BRIDGE_NAME)
                                webView.addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun startBlobStream(
                                            requestId: String,
                                            suggestedName: String?,
                                            detectedMime: String?,
                                            totalSize: Long,
                                        ): Boolean {
                                            val pending = pendingBlobDownloads.remove(requestId) ?: return false
                                            if (totalSize < 0L || totalSize > DownloadHelper.MAX_BLOB_STREAM_BYTES) {
                                                val detail = ctx.getString(
                                                    R.string.browser_download_too_large,
                                                    DownloadHelper.MAX_BLOB_STREAM_MB,
                                                )
                                                onBlobFailed(requestId, pending.first, detail)
                                                mainHandler.post {
                                                    onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                                }
                                                return false
                                            }
                                            val (fallbackName, fallbackMime) = pending
                                            val finalName = suggestedName?.takeIf { it.isNotBlank() } ?: fallbackName
                                            val finalMime = detectedMime?.takeIf { it.isNotBlank() } ?: fallbackMime
                                            val stream = DownloadHelper.openBlobDownloadStream(
                                                context = ctx,
                                                suggestedFilename = finalName,
                                                fallbackMimeType = finalMime,
                                                totalBytes = totalSize,
                                            ).getOrElse { err ->
                                                val detail = err.message ?: ctx.getString(R.string.browser_download_unsupported)
                                                onBlobFailed(requestId, finalName, detail)
                                                mainHandler.post {
                                                    onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                                }
                                                return false
                                            }
                                            activeBlobStreams.put(requestId, stream)?.abort()
                                            lastBlobProgressAt[requestId] = android.os.SystemClock.elapsedRealtime()
                                            onBlobProgress(requestId, stream.filename, 0L, totalSize)
                                            return true
                                        }

                                        @JavascriptInterface
                                        fun writeBlobChunk(requestId: String, base64Chunk: String): Boolean {
                                            val stream = activeBlobStreams[requestId] ?: return false
                                            return try {
                                                stream.writeBase64Chunk(base64Chunk)
                                                val written = stream.currentBytesWritten()
                                                val now = android.os.SystemClock.elapsedRealtime()
                                                val last = lastBlobProgressAt[requestId] ?: 0L
                                                if (now - last >= 100L || (stream.totalBytes > 0L && written >= stream.totalBytes)) {
                                                    lastBlobProgressAt[requestId] = now
                                                    onBlobProgress(requestId, stream.filename, written, stream.totalBytes)
                                                }
                                                true
                                            } catch (err: Exception) {
                                                activeBlobStreams.remove(requestId)?.abort()
                                                pendingBlobDownloads.remove(requestId)
                                                lastBlobProgressAt.remove(requestId)
                                                val detail = err.message ?: ctx.getString(R.string.download_error_unknown)
                                                onBlobFailed(requestId, stream.filename, detail)
                                                mainHandler.post {
                                                    onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                                }
                                                false
                                            }
                                        }

                                        @JavascriptInterface
                                        fun finishBlobStream(requestId: String) {
                                            pendingBlobDownloads.remove(requestId)
                                            lastBlobProgressAt.remove(requestId)
                                            val stream = activeBlobStreams.remove(requestId) ?: return
                                            val result = runCatching { stream.finish() }
                                            if (result.isFailure) {
                                                stream.abort()
                                            }
                                            mainHandler.post {
                                                result.onSuccess { saved ->
                                                    onBlobCompleted(requestId, saved)
                                                    android.widget.Toast.makeText(
                                                        ctx,
                                                        ctx.getString(R.string.downloads_toast_completed),
                                                        android.widget.Toast.LENGTH_SHORT,
                                                    ).show()
                                                }.onFailure { err ->
                                                    val detail = err.message ?: ctx.getString(R.string.download_error_unknown)
                                                    onBlobFailed(requestId, stream.filename, detail)
                                                    onMessage(UiText.Resource(R.string.browser_download_failed, detail))
                                                }
                                            }
                                        }

                                        @JavascriptInterface
                                        fun onBlobError(requestId: String, reason: String?) {
                                            val stream = activeBlobStreams.remove(requestId)
                                            val removed = pendingBlobDownloads.remove(requestId)
                                            lastBlobProgressAt.remove(requestId)
                                            stream?.abort()
                                            if (stream == null && removed == null) return
                                            val name = stream?.filename ?: removed?.first ?: "download"
                                            val detail = if (reason == "too_large") {
                                                ctx.getString(
                                                    R.string.browser_download_too_large,
                                                    DownloadHelper.MAX_BLOB_STREAM_MB,
                                                )
                                            } else {
                                                reason?.takeIf { it.isNotBlank() }
                                                    ?: ctx.getString(R.string.download_error_unknown)
                                            }
                                            onBlobFailed(requestId, name, detail)
                                            mainHandler.post {
                                                onMessage(UiText.Resource(R.string.browser_download_failed, detail))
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
                                        onMessageWithAction = onMessageWithAction,
                                        onMessage = onMessage,
                                    )
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    view?.evaluateJavascript(WebViewFactory.BLOB_INTERCEPTOR_SCRIPT, null)
                                    if (!url.isNullOrBlank() && url != lastNotifiedSslErrorUrl) {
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
                                    handler?.cancel()
                                    val failingUrl = error?.url.orEmpty()
                                    if (failingUrl.isNotBlank() && failingUrl != lastNotifiedSslErrorUrl) {
                                        lastNotifiedSslErrorUrl = failingUrl
                                        val reason = ctx.getString(sslErrorReasonRes(error?.primaryError))
                                        onMessage(UiText.Resource(R.string.browser_ssl_blocked, reason, failingUrl))
                                    }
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
                                    if (!isTrustedMediaOrigin(origin)) {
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

                                    val originKey = normalizeOriginKey(origin)
                                    val allAllowedForSession = mapping.all { (webRes, androidPerm) ->
                                        (originKey to webRes) in grantedSessionMediaOrigins &&
                                            ContextCompat.checkSelfPermission(ctx, androidPerm) == PackageManager.PERMISSION_GRANTED
                                    }
                                    if (allAllowedForSession) {
                                        request.grant(mapping.map { it.first }.toTypedArray())
                                    } else {
                                        pendingPermissionDialog?.first?.deny()
                                        pendingPermissionDialog = request to mapping
                                    }
                                }

                                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                                    if (request == null) return
                                    if (pendingPermissionDialog?.first === request) {
                                        pendingPermissionDialog = null
                                    }
                                    if (pendingWebPermission?.first === request) {
                                        pendingWebPermission = null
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
                                    val tempWebView = WebViewFactory.create(ctx, account.id, profileManager).apply {
                                        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                            handleDownload(
                                                targetView = view ?: this,
                                                url = url,
                                                userAgent = userAgent,
                                                contentDisposition = contentDisposition,
                                                mimeType = mimeType,
                                            )
                                            setDownloadListener(null)
                                            destroy()
                                        }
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
                                                        onMessageWithAction = onMessageWithAction,
                                                        onMessage = onMessage,
                                                    )
                                                    if (!handledExternally) {
                                                        view?.loadUrl(url)
                                                    }
                                                }
                                                popupView?.setDownloadListener(null)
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
                                handleDownload(
                                    targetView = webView,
                                    url = url,
                                    userAgent = userAgent,
                                    contentDisposition = contentDisposition,
                                    mimeType = mimeType,
                                )
                            }

                            webViewRef = webView
                            if (defaultUserAgent == null) {
                                defaultUserAgent = webView.settings.userAgentString
                            }
                            if (isNewlyCreated) {
                                webView.loadUrl(initialUrl)
                            } else {
                                isDesktopMode = webView.settings.userAgentString == DESKTOP_USER_AGENT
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

    pendingPermissionDialog?.let { (request, mapping) ->
        val originLabel = normalizeOriginKey(request.origin).ifBlank {
            request.origin?.toString().orEmpty()
        }
        val resourceLabels = mapping.mapNotNull { (webRes, _) ->
            when (webRes) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> stringResource(R.string.browser_media_permission_camera)
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> stringResource(R.string.browser_media_permission_microphone)
                else -> null
            }
        }.distinct().joinToString(" / ")

        AlertDialog(
            onDismissRequest = {
                request.deny()
                pendingPermissionDialog = null
            },
            title = { Text(stringResource(R.string.browser_media_permission_title)) },
            text = {
                Text(stringResource(R.string.browser_media_permission_body, originLabel, resourceLabels))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingPermissionDialog = null
                        val originKey = normalizeOriginKey(request.origin)
                        val missingPermissions = mapping
                            .map { it.second }
                            .distinct()
                            .filter {
                                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                            }
                        if (missingPermissions.isEmpty()) {
                            mapping.forEach { (webRes, _) ->
                                grantedSessionMediaOrigins.add(originKey to webRes)
                            }
                            request.grant(mapping.map { it.first }.toTypedArray())
                        } else {
                            pendingWebPermission?.first?.deny()
                            pendingWebPermission = request to mapping
                            webPermissionLauncher.launch(missingPermissions.toTypedArray())
                        }
                    },
                ) {
                    Text(stringResource(R.string.browser_media_permission_allow))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        request.deny()
                        pendingPermissionDialog = null
                    },
                ) {
                    Text(stringResource(R.string.browser_media_permission_deny))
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

internal fun sslErrorReasonRes(primaryError: Int?): Int = when (primaryError) {
    SslError.SSL_EXPIRED -> R.string.browser_ssl_reason_expired
    SslError.SSL_NOTYETVALID -> R.string.browser_ssl_reason_not_yet_valid
    SslError.SSL_IDMISMATCH -> R.string.browser_ssl_reason_id_mismatch
    SslError.SSL_UNTRUSTED -> R.string.browser_ssl_reason_untrusted
    SslError.SSL_DATE_INVALID -> R.string.browser_ssl_reason_date_invalid
    SslError.SSL_INVALID -> R.string.browser_ssl_reason_invalid
    else -> R.string.browser_ssl_reason_invalid
}

internal fun isTrustedMediaOrigin(origin: Uri?): Boolean {
    if (origin == null) return false
    val scheme = origin.scheme?.lowercase() ?: return false
    val host = origin.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
    return when (scheme) {
        "https" -> true
        "http" -> host == "localhost" || host == "127.0.0.1"
        else -> false
    }
}

internal fun normalizeOriginKey(origin: Uri?): String {
    if (origin == null) return ""
    val scheme = origin.scheme?.lowercase() ?: return ""
    val host = origin.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return ""
    val port = origin.port
    val showPort = port != -1 && !((scheme == "https" && port == 443) || (scheme == "http" && port == 80))
    return if (showPort) "$scheme://$host:$port" else "$scheme://$host"
}

private const val BLOB_BRIDGE_NAME = "MasBlobDownloader"
private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

private fun handleUrlAction(
    context: android.content.Context,
    url: String,
    isForMainFrame: Boolean,
    targetWebView: WebView?,
    onMessageWithAction: (UiText, UiText, () -> Unit) -> Unit,
    onMessage: (UiText) -> Unit,
): Boolean {
    if (isForMainFrame && url.trim().startsWith("http://", ignoreCase = true)) {
        val label = DownloadHelper.guessFilename(url, contentDisposition = null, mimeType = null)
        onMessageWithAction(
            UiText.Resource(R.string.browser_download_http_external, label),
            UiText.Resource(R.string.browser_download_open_external),
        ) {
            val result = ExternalLinkHandler.openExternal(context, url)
            if (result is ExternalOpenResult.Failed) {
                onMessage(result.failure.toUiText())
            }
        }
        return true
    }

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
