// SPDX-License-Identifier: Apache-2.0
package dev.quicktransfer.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebMessageCompat
import dev.quicktransfer.app.core.*
import dev.quicktransfer.app.data.WebSheetOutbox
import dev.quicktransfer.app.ipc.HostRegistry
import dev.quicktransfer.app.ipc.ITransferHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back

@Composable
internal fun WebSheetPage(readRecord: () -> TransferRecord?, state: TransferUiState, back: () -> Unit, connect: () -> Unit,
    connection: ITransferHost? = HostRegistry.connection.collectAsState().value) {
    val scope = rememberCoroutineScope()
    val events = remember { Mutex() }
    val record = readRecord()
    val latestRecord by rememberUpdatedState(readRecord)
    val latestBack by rememberUpdatedState(back)
    val host = connection?.takeIf { record != null && state.host.connected && state.host.supported &&
        state.host.executionMode == record.executionMode && state.mode.name == record.executionMode }
    val latestHost by rememberUpdatedState(host)
    // A replacement page owns new browser state. Acknowledgements already in flight outlive that change.
    key(record?.id, record?.executionMode, record?.webSheetId) {
        WebSheetContent(record, state, back, connect, scope, events, host, { latestHost }, { latestRecord() }, { latestBack() })
    }
}

@Composable
private fun WebSheetContent(record: TransferRecord?, state: TransferUiState, back: () -> Unit, connect: () -> Unit,
    scope: CoroutineScope, events: Mutex, host: ITransferHost?, latestHost: () -> ITransferHost?,
    latestRecord: () -> TransferRecord?, onClosed: () -> Unit) {
    var sheet by remember { mutableStateOf<WebSheetRequest?>(null) }
    var error by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var generation by rememberSaveable(record?.id) { mutableIntStateOf(0) }
    var currentHost by rememberSaveable(record?.webSheetId) { mutableStateOf(record?.webSheetHost.orEmpty()) }
    var pendingCount by remember { mutableIntStateOf(0) }
    var permissionSettings by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val outbox = remember(context) { WebSheetOutbox(context) }
    val recordId = record?.id
    val sheetId = record?.webSheetId.orEmpty()
    fun current() = latestRecord()?.takeIf { it.id == recordId && it.executionMode == record?.executionMode && it.webSheetId == sheetId }
    fun ready() = !finished && host != null && host === latestHost() && current()?.acceptsWebSheet(sheetId) == true
    suspend fun flush() {
        val id = recordId ?: return
        if (host == null || !ready()) return
        sending = true
        try {
            val pending = withContext(Dispatchers.IO) { outbox.pending(id) }
            for (entry in pending) {
                if (!ready()) break
                if (entry.sheet != sheetId) {
                    withContext(Dispatchers.IO) { outbox.reject(entry.id, "原验证页面已结束") }
                    continue
                }
                val result = withContext(Dispatchers.IO) {
                    val reply = JSONObject(host.webSheetEvent(id, entry.sheet, entry.event))
                    outbox.acknowledge(entry.id, reply)
                    reply
                }
                if (result.optBoolean("close")) {
                    finished = true
                    val live = latestRecord()
                    if (live != null && live.id == id && live.executionMode == record?.executionMode &&
                        (live.webSheetId.isEmpty() || live.webSheetId == sheetId)) onClosed()
                    break
                }
                feedback = result.optString("message")
                if (result.optBoolean("rejected")) continue
                if (WebSheetEvent.parse(entry.event).action == WebAction.CHECK_STATUS) break
            }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            feedback = "验证结果已暂存。${failure.message ?: "连接服务后重试保存"}"
        } finally {
            pendingCount = withContext(Dispatchers.IO) { outbox.pending(id).size }
            sending = false
        }
    }
    LaunchedEffect(host, record?.phase, record?.updatedAt) {
        // Host publication can change phase before Binder returns. Do not cancel an in-flight acknowledgement.
        scope.launch { events.withLock {
            if (current() == null || sheetId.isEmpty()) { loading = false; return@withLock }
            flush()
            if (sheet != null) return@withLock
            if (host == null || recordId == null || !ready()) { loading = false; return@withLock }
            loading = true
            try {
                val request = withContext(Dispatchers.IO) { WebSheetRequest.parse(JSONObject(host.openWebSheet(recordId))) }
                if (ready()) {
                    check(request.id == sheetId && request.host == current()?.webSheetHost)
                    sheet = request
                    error = ""
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = "无法读取验证页面，请返回任务刷新状态"; loading = false
            }
        } }
    }
    val colors = uiColors()
    val dismissOperation = LocalDismissOperationMessage.current
    val processing = if (sending || record?.phase?.running == true) "正在处理验证结果" else null
    val status = processing ?: if (loading) "正在加载网页" else null
    Scaffold(containerColor = colors.canvas, topBar = {
        SmallTopAppBar(title = if (sheet != null && processing != null) processing else "运营商验证", navigationIcon = {
            IconAction(MiuixIcons.Back, "返回任务", back)
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            val request = sheet
            if (state.message.isNotBlank()) ActionMessage(state.message, dismissOperation,
                Modifier.fillMaxWidth().padding(12.dp))
            if (request != null) WebSheetHeader(currentHost.ifBlank { request.host }, status)
            if (host == null && sheetId.isNotEmpty()) {
                Column(Modifier.padding(16.dp)) { EmptyState(if (state.host.connected) "原服务暂不可用" else "服务已断开",
                    "重新连接后继续原任务的网页验证。", "连接服务", connect) }
            } else if (error.isNotEmpty()) {
                Column(Modifier.padding(16.dp)) {
                    Text(error, color = colors.secondary, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.statusLiveRegion())
                    if (request != null) InlineAction("重新加载网页", !sending, { error = ""; generation++; loading = true }, Modifier.fillMaxWidth())
                }
            }
            if (pendingCount > 0) InlineAction("重试保存验证结果", ready() && !sending,
                { scope.launch { events.withLock { flush() } } }, Modifier.padding(horizontal = 16.dp).fillMaxWidth())
            if (permissionSettings) InlineAction("打开权限设置", true, {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${Contract.APP}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, Modifier.padding(horizontal = 16.dp).fillMaxWidth())
            if (request == null && !loading && error.isEmpty() && (sheetId.isEmpty() || finished)) {
                Column(Modifier.padding(16.dp)) { EmptyState("验证页面已结束", "返回任务查看最新结果。", "返回任务", back) }
            }
            if (feedback.isNotEmpty()) Text(feedback, color = colors.secondary, fontSize = 14.sp, lineHeight = 21.sp,
                modifier = Modifier.padding(16.dp).statusLiveRegion())
            if (request == null && status != null) LoadingLine(status, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (request != null) key(request.id, generation) {
                CarrierWebView(request, Modifier.weight(1f).fillMaxWidth(),
                    onPermissionSettings = { permissionSettings = true },
                    onLocation = { currentHost = it }, onLoading = { loading = it }, onError = { error = it; loading = false }, onEvent = { raw ->
                        scope.launch {
                            events.withLock {
                                if (finished || current() == null) return@withLock
                                try {
                                    withContext(Dispatchers.IO) { outbox.add(requireNotNull(recordId), request.id, raw) }
                                    pendingCount = withContext(Dispatchers.IO) { outbox.pending(requireNotNull(recordId)).size }
                                    if (latestHost() == null) feedback = "验证结果已暂存，连接服务后将继续保存"
                                    else flush()
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    feedback = failure.message ?: "验证结果未能保存，请保持当前页面并重试"
                                }
                            }
                        }
                    })
            }
        }
    }
}

@Composable
internal fun WebSheetHeader(host: String, status: String?) {
    // Redirects can change both the host and the loading state. Keep one row in either case.
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        key(host) {
            Text(host, modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                fontSize = 14.sp, color = uiColors().secondary, maxLines = 1)
        }
        Box(Modifier.size(20.dp)) {
            if (status != null) LoadingRing(20.dp, Modifier.statusLiveRegion().semantics { contentDescription = status })
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CarrierWebView(sheet: WebSheetRequest, modifier: Modifier, onLoading: (Boolean) -> Unit,
    onError: (String) -> Unit, onLocation: (String) -> Unit, onEvent: (String) -> Unit, onPermissionSettings: () -> Unit) {
    val loading by rememberUpdatedState(onLoading)
    val failure by rememberUpdatedState(onError)
    val event by rememberUpdatedState(onEvent)
    val location by rememberUpdatedState(onLocation)
    val history = rememberSaveable(sheet.id, saver = BrowserHistory.saver) { BrowserHistory() }
    val chrome = rememberCarrierWebChrome(origin = { history.view?.url?.let { url ->
        try { httpsOrigin(url) } catch (_: IllegalArgumentException) { null }
    } }, error = onError, settings = onPermissionSettings)
    AndroidView(modifier = modifier, factory = { context ->
        history.createView(context) {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.allowFileAccess = false; settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(false)
            webChromeClient = chrome
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            val supported = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            if (!supported) {
                post { failure("请先更新 Android System WebView，再打开运营商网页") }
            } else {
                WebViewCompat.addWebMessageListener(this, "EsimTransferBridge", setOf(sheet.origin)) { _, message, origin, mainFrame, _ ->
                    if (mainFrame && message.type == WebMessageCompat.TYPE_STRING && httpsOrigin(origin.toString()) == sheet.origin) message.data?.let(event)
                }
                WebViewCompat.addDocumentStartJavaScript(this, ODSA_BRIDGE, setOf(sheet.origin))
                val initialPost = WebSheetPost(sheet, settings.userAgentString,
                    navigate = { url -> post { loadUrl(url) } }, error = { text -> post { failure(text) } },
                    initialPostAllowed = !history.started)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (request.url.scheme == "https") {
                            if (request.isForMainFrame) location(request.url.host.orEmpty())
                            return false
                        }
                        if (request.isForMainFrame) failure("验证网页请求打开外部应用，当前页面已保留")
                        return true
                    }
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        if (request.isForMainFrame) initialPost.intercept(request.url.toString()) else null
                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                        chrome.navigation(url?.let { try { httpsOrigin(it) } catch (_: IllegalArgumentException) { null } })
                        location(url?.let { android.net.Uri.parse(it).host }.orEmpty()); loading(true)
                    }
                    override fun onPageFinished(view: WebView, url: String?) {
                        location(url?.let { android.net.Uri.parse(it).host }.orEmpty()); loading(false)
                    }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) failure("网页加载失败，请检查网络后重新加载")
                    }
                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                        if (request.isForMainFrame) failure("运营商网页暂不可用（${response.statusCode}），可稍后重新加载")
                    }
                    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                        handler.cancel(); failure("无法验证运营商网页的 HTTPS 连接，请检查网络和系统时间")
                    }
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        failure("网页进程已结束，请重新加载网页"); return true
                    }
                }
                val restored = history.saved?.let { restoreState(it) }
                if (restored != null) {
                    location(restored.currentItem?.url?.let { android.net.Uri.parse(it).host }.orEmpty())
                    loading(false)
                } else if (history.started) {
                    post { failure("验证页面已中断，请重新加载网页；原转移任务仍保留") }
                } else {
                    history.started = true
                    loadUrl(sheet.navigationUrl)
                }
            }
        }
    }, onRelease = history::release)
}

/** Preserve WebView navigation across configuration changes; failed restoration never replays POST. */
internal class BrowserHistory(var saved: Bundle? = null) {
    var view: WebView? = null
        private set
    var started = saved?.getBoolean("esim.started") == true
    private var pendingLayout: View.OnLayoutChangeListener? = null

    fun createView(context: Context, onReady: WebView.() -> Unit): WebView = WebView(context).also { browser ->
        // WebView treats WRAP_CONTENT as a zero-height CSS viewport for percentage-height pages.
        browser.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int) {
                if (right <= left || bottom <= top) return
                // A later IME or window resize must never repeat the initial navigation.
                v.removeOnLayoutChangeListener(this)
                pendingLayout = null
                view = browser
                browser.onReady()
            }
        }
        pendingLayout = listener
        browser.addOnLayoutChangeListener(listener)
    }

    fun release(browser: WebView) {
        pendingLayout?.let { browser.removeOnLayoutChangeListener(it) }
        pendingLayout = null
        // An unlaid-out WebView must not overwrite the history waiting to be restored.
        if (view === browser) {
            capture()
            view = null
        }
        browser.stopLoading()
        browser.destroy()
    }

    fun capture(): Bundle = (view?.let { browser -> Bundle().also { browser.saveState(it) } } ?: saved ?: Bundle()).also {
        it.putBoolean("esim.started", started); saved = it
    }
    companion object { val saver = Saver<BrowserHistory, Bundle>(save = { it.capture() }, restore = { BrowserHistory(it) }) }
}

private val ODSA_BRIDGE = """
    (() => {
      const send = (event, args) => EsimTransferBridge.postMessage(JSON.stringify({event, args: args.map(v => v == null ? '' : String(v))}));
      const flow = {};
      ['profileReadyWithActivationCode', 'profileReadyWithDefaultSmdp', 'SelectionCompleted',
       'finishFlow', 'dismissFlow', 'deleteToken', 'checkProfileServiceStatus', 'deleteProfileInUse']
        .forEach(name => flow[name] = (...args) => send(name, args));
      Object.defineProperty(window, 'ODSAServiceFlow', {value: Object.freeze(flow), configurable: false});
    })();
""".trimIndent()
