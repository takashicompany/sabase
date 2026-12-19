@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package glass.sabase.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import app.jigglass.glass.PlatformContext
import glass.sabase.plugin.PluginLoadError
import glass.sabase.plugin.PluginOrigins
import glass.sabase.plugin.PluginPermission
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKMediaCaptureType
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKPermissionDecision
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKSecurityOrigin
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKURLSchemeHandlerProtocol
import platform.WebKit.WKURLSchemeTaskProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

actual val platformName: String = "ios"

internal object IosPlatformContext : PlatformContext()

@Composable
actual fun rememberPlatformContext(): PlatformContext = IosPlatformContext

// iOS の Bluetooth の許可は、SDK がつなぐときに OS が求める（アプリから先に求める API は使わない）。
// ここでは「設定でオフにされていて OS がもう聞かない」ときだけを見分ける
internal actual fun glassPermissionGranted(): Boolean =
    platform.CoreBluetooth.CBManager.authorization == platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways

internal actual suspend fun requestGlassPermission(): glass.sabase.glass.GlassPermission =
    when (platform.CoreBluetooth.CBManager.authorization) {
        platform.CoreBluetooth.CBManagerAuthorizationDenied,
        platform.CoreBluetooth.CBManagerAuthorizationRestricted,
        -> glass.sabase.glass.GlassPermission.BLOCKED
        else -> glass.sabase.glass.GlassPermission.GRANTED
    }

internal actual fun openAppSettings() {
    val url = NSURL.URLWithString(platform.UIKit.UIApplicationOpenSettingsURLString) ?: return
    platform.UIKit.UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>(), null)
}

/** プラグインの出どころの独自スキーム（sabase://<label>/） */
const val ORIGIN_SCHEME = "sabase"

internal actual fun originUrl(label: String): String = "$ORIGIN_SCHEME://$label"

internal actual fun labelOfUrl(url: String): String? {
    val prefix = "$ORIGIN_SCHEME://"
    if (!url.startsWith(prefix)) return null
    return url.removePrefix(prefix).substringBefore('/').substringBefore('?').substringBefore('#').lowercase().ifEmpty { null }
}

actual fun sabaseDataDir(): String {
    val dirs = platform.Foundation.NSSearchPathForDirectoriesInDomains(
        platform.Foundation.NSApplicationSupportDirectory,
        platform.Foundation.NSUserDomainMask,
        true,
    )
    val base = dirs.firstOrNull() as? String ?: (platform.Foundation.NSHomeDirectory() + "/Library/Application Support")
    return "$base/sabase"
}

actual fun readBundledBytes(path: String): ByteArray? {
    val base = NSBundle.mainBundle.resourcePath ?: return null
    val p = path.trimStart('/')
    if (p.split('/').any { it == ".." }) return null
    return NSData.dataWithContentsOfFile("$base/sabase/$p")?.toByteArray()
}

actual class KeyValueStore actual constructor(context: PlatformContext) {
    private val defaults = NSUserDefaults.standardUserDefaults
    actual fun getString(key: String): String? = defaults.stringForKey(key)
    actual fun putString(key: String, value: String?) {
        if (value == null) defaults.removeObjectForKey(key) else defaults.setObject(value, forKey = key)
    }
}

internal fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    if (n == 0) return ByteArray(0)
    val out = ByteArray(n)
    out.usePinned { pinned -> platform.posix.memcpy(pinned.addressOf(0), bytes, length) }
    return out
}

internal fun ByteArray.toNSData(): NSData = if (isEmpty()) {
    NSData()
} else {
    usePinned { pinned -> NSData.create(bytes = pinned.addressOf(0), length = size.toULong()) }
}

/** 枠の出どころ（scheme://host[:port]） */
internal fun WKSecurityOrigin.text(): String {
    val p = port.toInt()
    return "${protocol.lowercase()}://${host.lowercase()}" + if (p > 0) ":$p" else ""
}

/**
 * `window.webkit.messageHandlers.sabera.postMessage(json)` を受ける（メインスレッドで呼ばれる）。
 * プラグインの出どころのいちばん上の枠から届いたものだけ渡す。位置の許可の問い合わせ（kind: "permission"）は onPermission へ。
 */
internal class MessageHandler(
    private val origin: () -> String?,
    private val onMessage: (String) -> Unit,
    private val onPermission: ((PluginPermission, (Boolean) -> Unit) -> Unit)? = null,
    private val reply: (String) -> Unit = {},
) : NSObject(), WKScriptMessageHandlerProtocol {
    override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
        val frame: WKFrameInfo = didReceiveScriptMessage.frameInfo
        if (!frame.mainFrame || frame.securityOrigin.text() != origin()) return
        val body = didReceiveScriptMessage.body as? String ?: return
        if (body.contains("\"permission\"")) {
            val msg = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            if (msg?.get("kind")?.jsonPrimitive?.contentOrNull == "permission") {
                val id = msg["id"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return
                val ask = onPermission
                if (ask == null) reply("window.__sabasePermission && window.__sabasePermission($id, false);")
                else ask(PluginPermission.LOCATION) { ok -> reply("window.__sabasePermission && window.__sabasePermission($id, $ok);") }
                return
            }
        }
        onMessage(body)
    }
}

/**
 * 位置の取得の前にアプリに尋ねる（WKWebView には位置の許可を受け取る口が無いため、ページの中で包む）。
 * いちばん上の枠だけで尋ね、ほかの枠では断る。
 */
internal const val LOCATION_GUARD = """(function(){
  var g = navigator.geolocation; if (!g) return;
  var get = g.getCurrentPosition.bind(g), watch = g.watchPosition.bind(g);
  var top = window.top === window, seq = 0, waits = {};
  window.__sabasePermission = function(id, ok){ var w = waits[id]; delete waits[id]; if (w) w(ok); };
  function ask(cb){
    if (!top || !window.webkit || !window.webkit.messageHandlers.sabera) { cb(false); return; }
    var id = ++seq; waits[id] = cb;
    window.webkit.messageHandlers.sabera.postMessage(JSON.stringify({sabera:1, kind:'permission', permission:'location', id:id}));
  }
  function denied(ng){ if (ng) ng({code:1, message:'User denied Geolocation', PERMISSION_DENIED:1}); }
  g.getCurrentPosition = function(ok, ng, o){ ask(function(y){ y ? get(ok, ng, o) : denied(ng); }); };
  g.watchPosition = function(ok, ng, o){ var real = -1, stop = false;
    ask(function(y){ if (!y) { denied(ng); return; } if (!stop) real = watch(ok, ng, o); });
    var id = ++seq; var clear = g.clearWatch.bind(g);
    g.clearWatch = (function(prev){ return function(x){ if (x === id) { stop = true; if (real >= 0) clear(real); } else prev(x); }; })(g.clearWatch);
    return id; };
})();"""

/** sabase://<label>/<path> を返す。own 以外の出どころ（他のプラグイン）は 404 */
internal class OriginSchemeHandler(private val own: String?) : NSObject(), WKURLSchemeHandlerProtocol {
    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, startURLSchemeTask: WKURLSchemeTaskProtocol) {
        val url = startURLSchemeTask.request.URL ?: return
        val label = url.host?.lowercase()
        // NSURL.path は末尾の / を落とすので、元の文字列で補う
        val raw = (url.absoluteString ?: "").substringBefore('?').substringBefore('#')
        val decoded = (url.path ?: "/").trimStart('/')
        val path = if (raw.endsWith("/") && decoded.isNotEmpty() && !decoded.endsWith("/")) "$decoded/" else decoded
        val data = if (label != null && label == own) PluginOrigins.resolve(label, path) else null
        val file = if (path.isEmpty() || path.endsWith("/")) "index.html" else path
        val response = NSHTTPURLResponse(
            uRL = url,
            statusCode = if (data != null) 200L else 404L,
            HTTPVersion = "HTTP/1.1",
            headerFields = mapOf<Any?, Any?>("Content-Type" to mimeTypeOf(file), "Cache-Control" to "no-cache"),
        )
        startURLSchemeTask.didReceiveResponse(response)
        startURLSchemeTask.didReceiveData(data?.toNSData() ?: NSData())
        startURLSchemeTask.didFinish()
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, stopURLSchemeTask: WKURLSchemeTaskProtocol) = Unit
}

/** マイク・カメラを求められたら、プラグインの出どころからのときだけアプリに尋ねる */
/** いちばん上の枠のページが読み込めなかったことを知らせる */
internal class PluginNavigationDelegate(
    private val onLoadError: (PluginLoadError) -> Unit,
) : NSObject(), WKNavigationDelegateProtocol {
    private fun failed(webView: WKWebView, error: NSError) {
        // 取りやめ（別のページへ移ったなど）は失敗にしない
        if (error.domain == NSURLErrorDomain && error.code == -999L) return
        if (error.domain == "WebKitErrorDomain" && error.code == 102L) return
        val ssl = error.domain == NSURLErrorDomain && error.code in -1206L..-1200L
        val kind = if (ssl) PluginLoadError.Kind.SSL else PluginLoadError.Kind.NETWORK
        onLoadError(PluginLoadError(kind, webView.URL?.absoluteString ?: "", error.code.toInt(), error.localizedDescription))
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) = failed(webView, withError)

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) = failed(webView, withError)

    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationResponse: WKNavigationResponse,
        decisionHandler: (WKNavigationResponsePolicy) -> Unit,
    ) {
        val r = decidePolicyForNavigationResponse.response as? NSHTTPURLResponse
        if (decidePolicyForNavigationResponse.forMainFrame && r != null && r.statusCode >= 400L) {
            onLoadError(PluginLoadError(PluginLoadError.Kind.HTTP, r.URL?.absoluteString ?: "", r.statusCode.toInt(), ""))
        }
        decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow)
    }
}

internal class PluginUIDelegate(
    private val origin: () -> String?,
    private val ask: (PluginPermission, (Boolean) -> Unit) -> Unit,
) : NSObject(), WKUIDelegateProtocol {
    override fun webView(
        webView: WKWebView,
        requestMediaCapturePermissionForOrigin: WKSecurityOrigin,
        initiatedByFrame: WKFrameInfo,
        type: WKMediaCaptureType,
        decisionHandler: (WKPermissionDecision) -> Unit,
    ) {
        if (requestMediaCapturePermissionForOrigin.text() != origin()) {
            decisionHandler(WKPermissionDecision.WKPermissionDecisionDeny)
            return
        }
        val kinds = when (type) {
            WKMediaCaptureType.WKMediaCaptureTypeMicrophone -> listOf(PluginPermission.MICROPHONE)
            WKMediaCaptureType.WKMediaCaptureTypeCamera -> listOf(PluginPermission.CAMERA)
            else -> listOf(PluginPermission.CAMERA, PluginPermission.MICROPHONE)
        }
        fun next(rest: List<PluginPermission>) {
            if (rest.isEmpty()) {
                // OS の許可がまだ無ければ、ここで OS が確認を出す
                decisionHandler(WKPermissionDecision.WKPermissionDecisionGrant)
                return
            }
            ask(rest.first()) { ok -> if (ok) next(rest.drop(1)) else decisionHandler(WKPermissionDecision.WKPermissionDecisionDeny) }
        }
        next(kinds)
    }
}

/** 今のページがプラグインの出どころのときだけ JS を動かす（外のサイトへ移ったら届けない） */
internal fun evaluateIfOwn(webView: WKWebView, origin: String?, js: String) {
    val current = webView.URL?.absoluteString?.let { originOf(it) }
    if (origin != null && current == origin) webView.evaluateJavaScript(js, completionHandler = null)
}

/** プラグインの WebView の設定（出どころ・メッセージの口・位置の確認） */
internal fun pluginConfiguration(
    own: String?,
    dataStore: WKWebsiteDataStore,
    handler: MessageHandler,
): WKWebViewConfiguration {
    val config = WKWebViewConfiguration()
    config.websiteDataStore = dataStore
    config.setURLSchemeHandler(OriginSchemeHandler(own), forURLScheme = ORIGIN_SCHEME)
    config.userContentController.addScriptMessageHandler(handler, name = "sabera")
    config.userContentController.addUserScript(
        WKUserScript(source = LOCATION_GUARD, injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, forMainFrameOnly = false),
    )
    config.allowsInlineMediaPlayback = true
    return config
}

@Composable
internal actual fun SaberaWebView(
    url: String,
    controller: WebViewController,
    onMessage: (String) -> Unit,
    onPermission: (PluginPermission, (Boolean) -> Unit) -> Unit,
    onLoadError: (PluginLoadError) -> Unit,
    debuggable: Boolean,
    modifier: Modifier,
) {
    val currentOnMessage by rememberUpdatedState(onMessage)
    val currentOnPermission by rememberUpdatedState(onPermission)
    val currentOnLoadError by rememberUpdatedState(onLoadError)
    val origin = originOf(url)
    val own = labelOfUrl(url)
    val holder = remember { arrayOfNulls<WKWebView>(1) }
    val handler = remember(url) {
        MessageHandler(
            origin = { origin },
            onMessage = { currentOnMessage(it) },
            onPermission = { kind, answer -> currentOnPermission(kind, answer) },
            reply = { js -> holder[0]?.let { evaluateIfOwn(it, origin, js) } },
        )
    }
    val uiDelegate = remember(url) { PluginUIDelegate({ origin }) { kind, answer -> currentOnPermission(kind, answer) } }
    val navDelegate = remember(url) { PluginNavigationDelegate { currentOnLoadError(it) } }
    UIKitView(
        factory = {
            val config = pluginConfiguration(own, WKWebsiteDataStore.defaultDataStore(), handler)
            val webView = WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = config)
            holder[0] = webView
            webView.UIDelegate = uiDelegate
            webView.navigationDelegate = navDelegate
            // Safari の Web インスペクタから調べられるのは、アプリが開発用に指定したときだけ
            webView.inspectable = debuggable
            controller.evaluate = { js -> evaluateIfOwn(webView, origin, js) }
            controller.reloadImpl = { webView.reload() }
            controller.goBackImpl = {
                if (webView.canGoBack) {
                    webView.goBack()
                    true
                } else {
                    false
                }
            }
            NSURL.URLWithString(url)?.let { webView.loadRequest(NSURLRequest.requestWithURL(it)) }
            webView
        },
        modifier = modifier,
        onRelease = { webView ->
            controller.evaluate = {}
            controller.reloadImpl = {}
            controller.goBackImpl = { false }
            holder[0] = null
            webView.configuration.userContentController.removeScriptMessageHandlerForName("sabera")
            webView.stopLoading()
        },
        properties = UIKitInteropProperties(isInteractive = true, isNativeAccessibilityEnabled = true),
    )
}
