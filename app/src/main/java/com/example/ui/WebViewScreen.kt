package com.example.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.webview.AndroidMcpBridge
import kotlinx.coroutines.flow.SharedFlow

private const val DEEPSEEK_URL = "https://chat.deepseek.com"
private const val CONSOLE_ERROR_THROTTLE_MS = 3_000L
private val IN_WEBVIEW_SCHEMES = setOf("https", "http", "about", "blob", "data")

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewScreen(
    savedPatchCode: String,
    reloadTrigger: Int,
    isSettingsVisible: Boolean,
    jsCallbacks: SharedFlow<JsCallbackEvent>,
    mcpBridge: AndroidMcpBridge,
    onOpenSettings: () -> Unit,
    onNotifyMessage: (String) -> Unit,
) {
    val latestPatchCode by rememberUpdatedState(savedPatchCode)
    val latestNotify by rememberUpdatedState(onNotifyMessage)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var pendingFileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFileChooserCallback
        pendingFileChooserCallback = null
        if (callback == null) return@rememberLauncherForActivityResult

        val uris = extractSelectedUris(result.resultCode, result.data)
        callback.onReceiveValue(uris)
    }

    BackHandler(enabled = !isSettingsVisible && canGoBack) {
        webViewRef?.goBack()
    }

    LaunchedEffect(reloadTrigger) {
        if (reloadTrigger > 0) {
            webViewRef?.reload()
        }
    }

    LaunchedEffect(jsCallbacks) {
        jsCallbacks.collect { event ->
            val wv = webViewRef ?: return@collect
            AndroidMcpBridge.deliverResultToWebView(
                webView = wv,
                requestId = event.requestId,
                resultJson = event.resultJson,
                isError = event.isError,
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileChooserCallback?.onReceiveValue(null)
            pendingFileChooserCallback = null
            CookieManager.getInstance().flush()
            webViewRef?.apply {
                removeJavascriptInterface(AndroidMcpBridge.INTERFACE_NAME)
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding(),
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag("deepseek_webview"),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    configureWebView(
                        webView = this,
                        context = ctx,
                        mcpBridge = mcpBridge,
                        getPatchCode = { latestPatchCode },
                        onCanGoBackChanged = { canGoBack = it },
                        onProgressChanged = { loadProgress = it },
                        onShowFileChooser = { callback, params ->
                            pendingFileChooserCallback?.onReceiveValue(null)
                            pendingFileChooserCallback = callback
                            val intent = buildFileChooserIntent(params)
                            try {
                                fileChooserLauncher.launch(intent)
                                true
                            } catch (_: Exception) {
                                pendingFileChooserCallback = null
                                callback.onReceiveValue(null)
                                false
                            }
                        },
                        onDownload = { url, userAgent, contentDisposition, mimeType ->
                            handleDownload(
                                context = ctx,
                                url = url,
                                userAgent = userAgent,
                                contentDisposition = contentDisposition,
                                mimeType = mimeType,
                                onNotify = { latestNotify(it) },
                            )
                        },
                        onMainFrameError = { msg -> latestNotify(msg) },
                    )
                    loadUrl(DEEPSEEK_URL, emptyMap())
                    webViewRef = this
                }
            },
        )

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.TopCenter)
                    .testTag("webview_loading_indicator"),
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .size(48.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
            tonalElevation = 4.dp,
            shadowElevation = 4.dp,
        ) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("open_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.cd_open_settings),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebView(
    webView: WebView,
    context: Context,
    mcpBridge: AndroidMcpBridge,
    getPatchCode: () -> String,
    onCanGoBackChanged: (Boolean) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onShowFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean,
    onDownload: (String, String, String, String) -> Unit,
    onMainFrameError: (String) -> Unit,
) {
    WebView.setWebContentsDebuggingEnabled(true)
    webView.setBackgroundColor(Color.WHITE)

    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(webView, true)

    webView.settings.apply {
        javaScriptEnabled = true
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(false)
        domStorageEnabled = true
        databaseEnabled = true
        cacheMode = WebSettings.LOAD_DEFAULT
        loadsImagesAutomatically = true
        allowContentAccess = true
        allowFileAccess = true
        mediaPlaybackRequiresUserGesture = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        if (!userAgentString.contains("Mobile")) {
            userAgentString = "$userAgentString Mobile"
        }
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
    }

    webView.addJavascriptInterface(mcpBridge, AndroidMcpBridge.INTERFACE_NAME)

    var lastInjectedUrl: String? = null
    var lastConsoleErrorAt = 0L

    fun injectPatchIfPresent(view: WebView?) {
        val patch = getPatchCode()
        if (view != null && patch.isNotBlank()) {
            view.evaluateJavascript(patch, null)
        }
    }

    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val uri = request?.url ?: return false
            val scheme = uri.scheme?.lowercase()
            if (scheme == null || scheme in IN_WEBVIEW_SCHEMES) {
                return false
            }
            try {
                val intent = if (scheme == "intent") {
                    Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                } else {
                    Intent(Intent.ACTION_VIEW, uri)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                // No handler available for external scheme
            }
            return true
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            CookieManager.getInstance().flush()
            onCanGoBackChanged(view?.canGoBack() == true)
            lastInjectedUrl = url
            injectPatchIfPresent(view)
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            onCanGoBackChanged(view?.canGoBack() == true)
            if (!url.isNullOrBlank() && url != lastInjectedUrl) {
                lastInjectedUrl = url
                injectPatchIfPresent(view)
            }
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
        ) {
            super.onReceivedError(view, request, error)
            if (request?.isForMainFrame == true) {
                val desc = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: "Failed to load page"
                onMainFrameError("Page load error: $desc")
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: WebResourceResponse?,
        ) {
            super.onReceivedHttpError(view, request, errorResponse)
            if (request?.isForMainFrame == true) {
                val code = errorResponse?.statusCode ?: 0
                val host = request.url?.host ?: request.url?.toString().orEmpty()
                onMainFrameError("HTTP $code loading $host")
            }
        }

        override fun onReceivedSslError(
            view: WebView?,
            handler: SslErrorHandler?,
            error: SslError?,
        ) {
            handler?.cancel()
            val host = error?.url?.let { Uri.parse(it).host ?: it } ?: DEEPSEEK_URL
            onMainFrameError("SSL error (${error?.primaryError ?: -1}) loading $host")
        }
    }

    webView.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            super.onProgressChanged(view, newProgress)
            onProgressChanged(newProgress)
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
            if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastConsoleErrorAt >= CONSOLE_ERROR_THROTTLE_MS) {
                    lastConsoleErrorAt = now
                    val msg = consoleMessage.message().orEmpty().trim()
                    if (msg.isNotEmpty()) {
                        onMainFrameError("JS error: ${msg.take(120)}")
                    }
                }
            }
            return super.onConsoleMessage(consoleMessage)
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            if (filePathCallback == null) return false
            return onShowFileChooser(filePathCallback, fileChooserParams)
        }
    }

    webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
        onDownload(url, userAgent, contentDisposition, mimeType)
    }
}

private fun buildFileChooserIntent(params: WebChromeClient.FileChooserParams?): Intent {
    val intent = try {
        params?.createIntent()
    } catch (_: Exception) {
        null
    } ?: Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
    }

    if (params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    }
    return intent
}

private fun extractSelectedUris(resultCode: Int, data: Intent?): Array<Uri>? {
    if (resultCode != Activity.RESULT_OK || data == null) return null
    val clipData = data.clipData
    if (clipData != null && clipData.itemCount > 0) {
        return Array(clipData.itemCount) { index -> clipData.getItemAt(index).uri }
    }
    return WebChromeClient.FileChooserParams.parseResult(resultCode, data)
        ?: data.data?.let { arrayOf(it) }
}

private fun handleDownload(
    context: Context,
    url: String,
    userAgent: String,
    contentDisposition: String,
    mimeType: String,
    onNotify: (String) -> Unit,
) {
    if (!url.startsWith("https://", ignoreCase = true)) {
        onNotify("Only HTTPS downloads are supported")
        return
    }
    try {
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val request = DownloadManager.Request(Uri.parse(url)).apply {
            setMimeType(mimeType)
            CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
            addRequestHeader("User-Agent", userAgent)
            setTitle(fileName)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            } else {
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
            }
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.enqueue(request)
        onNotify(context.getString(R.string.msg_download_started))
    } catch (e: Exception) {
        onNotify("${context.getString(R.string.err_download_failed)}: ${e.message ?: "unknown error"}")
    }
}
