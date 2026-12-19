package glass.sabase.platform

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import android.net.http.SslError
import android.webkit.GeolocationPermissions
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.jigglass.glass.PlatformContext
import glass.sabase.plugin.PluginLoadError
import glass.sabase.plugin.PluginOrigins
import glass.sabase.plugin.PluginPermission

actual val platformName: String = "android"

@Composable
actual fun rememberPlatformContext(): PlatformContext = LocalContext.current

internal actual fun glassPermissionGranted(): Boolean = SabaseAndroid.blePermissionGranted()

internal actual suspend fun requestGlassPermission(): glass.sabase.glass.GlassPermission =
    SabaseAndroid.requestBlePermission()

internal actual fun openAppSettings() = SabaseAndroid.openAppSettings()

/**
 * プラグインの出どころ（https://sabase-<label>.invalid）。.invalid は実在しないので外に出ることはない。
 * 共通の親ドメインを持たせない（cookie を親ドメインに置いて他のプラグインと分け合えないように）
 */
private const val HOST_PREFIX = "sabase-"
private const val HOST_SUFFIX = ".invalid"

internal actual fun originUrl(label: String): String = "https://$HOST_PREFIX$label$HOST_SUFFIX"

/** sabase の出どころのホストなら、その名前 */
private fun labelOfHost(host: String): String? {
    val h = host.lowercase()
    if (!h.startsWith(HOST_PREFIX) || !h.endsWith(HOST_SUFFIX)) return null
    return h.removePrefix(HOST_PREFIX).removeSuffix(HOST_SUFFIX).takeIf { it.isNotEmpty() && !it.contains('.') }
}

internal actual fun labelOfUrl(url: String): String? {
    val u = Uri.parse(url)
    if (u.scheme != "https") return null
    return u.host?.let { labelOfHost(it) }
}

/** SabaseAndroid.start が覚えておく（assets を読むため） */
internal var appContext: Context? = null

internal fun appContextOrThrow(): Context = appContext ?: error("SabaseAndroid.start が呼ばれていない")

actual fun sabaseDataDir(): String = appContextOrThrow().filesDir.resolve("sabase").absolutePath

actual fun readBundledBytes(path: String): ByteArray? = try {
    appContext?.assets?.open("sabase/${path.trimStart('/')}")?.use { it.readBytes() }
} catch (e: java.io.IOException) {
    null
}

actual class KeyValueStore actual constructor(context: PlatformContext) {
    private val prefs = (context as Context).applicationContext.getSharedPreferences("sabase", Context.MODE_PRIVATE)
    actual fun getString(key: String): String? = prefs.getString(key, null)
    actual fun putString(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
}

/**
 * プラグインの出どころへの要求に答える。own は「この WebView のプラグインの出どころ」の名前。
 * own 以外の sabase の出どころ（他のプラグイン）には 404 を返す。sabase の出どころでなければ null（ふつうに通信する）。
 */
internal fun interceptPluginRequest(own: String?, url: Uri): WebResourceResponse? {
    val host = url.host?.lowercase() ?: return null
    if (!host.endsWith(HOST_SUFFIX)) return null
    val label = labelOfHost(host)
    val path = (url.path ?: "/").trimStart('/')
    val data = if (url.scheme == "https" && label != null && label == own) PluginOrigins.resolve(label, path) else null
    val headers = mapOf("Cache-Control" to "no-cache")
    return if (data != null) {
        val file = if (path.isEmpty() || path.endsWith("/")) "index.html" else path
        WebResourceResponse(mimeTypeOf(file).substringBefore(';'), "utf-8", 200, "OK", headers, data.inputStream())
    } else {
        WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers, ByteArray(0).inputStream())
    }
}

/** 要求された OS の許可の種類 */
private fun permissionsOf(resources: Array<String>): List<PluginPermission>? {
    val kinds = mutableListOf<PluginPermission>()
    for (r in resources) {
        when (r) {
            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> kinds += PluginPermission.MICROPHONE
            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> kinds += PluginPermission.CAMERA
            else -> return null // それ以外（保護されたメディアなど）は断る
        }
    }
    return kinds.ifEmpty { null }
}

/** 種類を1つずつアプリに尋ね、全部よければ OS の許可を求める */
private fun askAll(
    kinds: List<PluginPermission>,
    ask: (PluginPermission, (Boolean) -> Unit) -> Unit,
    done: (Boolean) -> Unit,
) {
    if (kinds.isEmpty()) {
        done(true)
        return
    }
    ask(kinds.first()) { ok -> if (!ok) done(false) else askAll(kinds.drop(1), ask, done) }
}

/** プラグインの WebView の OS の許可の扱い。アプリが答えたものだけ OS に求める */
internal class PluginChromeClient(
    private val pluginOrigin: () -> String?,
    private val ask: (PluginPermission, (Boolean) -> Unit) -> Unit,
) : WebChromeClient() {
    override fun onPermissionRequest(request: PermissionRequest) {
        val kinds = permissionsOf(request.resources)
        val from = originOf(request.origin.toString().trimEnd('/'))
        if (kinds == null || from == null || from != pluginOrigin()) {
            request.deny()
            return
        }
        askAll(kinds, ask) { ok ->
            if (!ok) {
                request.deny()
            } else {
                SabaseAndroid.requestOsPermissions(kinds) { granted -> if (granted) request.grant(request.resources) else request.deny() }
            }
        }
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
        val from = origin?.let { originOf(it.trimEnd('/')) }
        if (from == null || from != pluginOrigin()) {
            callback?.invoke(origin, false, false)
            return
        }
        ask(PluginPermission.LOCATION) { ok ->
            if (!ok) {
                callback?.invoke(origin, false, false)
            } else {
                SabaseAndroid.requestOsPermissions(listOf(PluginPermission.LOCATION)) { granted -> callback?.invoke(origin, granted, false) }
            }
        }
    }
}

/**
 * プラグインとのやりとりの口（window.SaberaNative）を、プラグインの出どころのいちばん上の枠だけに付ける。
 * sabase → プラグインは、最後にメッセージをくれたページへの返事の口で返す（そのページが外へ移ったら届かない）。
 * 返り値は「プラグインへ届ける」関数。付けられない古い WebView では null。
 */
internal fun attachMessageChannel(webView: WebView, origin: String, onMessage: (String) -> Unit): ((String) -> Unit)? {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
        Log.w("sabase", "この WebView はプラグインとのやりとりに対応していない（WEB_MESSAGE_LISTENER）")
        return null
    }
    var reply: JavaScriptReplyProxy? = null
    WebViewCompat.addWebMessageListener(webView, "SaberaNative", setOf(origin)) { _, message, sourceOrigin, isMainFrame, proxy ->
        val from = originOf(sourceOrigin.toString().trimEnd('/'))
        if (!isMainFrame || from != origin) return@addWebMessageListener
        reply = proxy
        message.data?.let(onMessage)
    }
    return { json -> reply?.postMessage(json) }
}

/** 今のページがプラグインの出どころのときだけ JS を動かす（外のサイトへ移ったら届けない） */
internal fun evaluateIfOwn(webView: WebView, origin: String?, js: String) {
    val current = webView.url?.let { originOf(it) }
    if (origin != null && current == origin) webView.evaluateJavascript(js, null)
}

/** 同じページか（末尾の / の有る無しは見ない） */
private fun isSamePage(a: String, b: String?): Boolean =
    b != null && a.isNotEmpty() && a.substringBefore('#').trimEnd('/') == b.substringBefore('#').trimEnd('/')

@SuppressLint("SetJavaScriptEnabled")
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
    val own = labelOfUrl(url)
    val origin = originOf(url)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            // chrome://inspect から調べられるのは、アプリが開発用に指定したときだけ
            WebView.setWebContentsDebuggingEnabled(debuggable)
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.setGeolocationEnabled(true)
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webChromeClient = PluginChromeClient({ origin }) { kind, answer -> currentOnPermission(kind, answer) }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        interceptPluginRequest(own, request.url)

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (!request.isForMainFrame) return
                        currentOnLoadError(
                            PluginLoadError(PluginLoadError.Kind.NETWORK, request.url.toString(), error.errorCode, error.description?.toString() ?: ""),
                        )
                    }

                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                        if (!request.isForMainFrame || response.statusCode < 400) return
                        currentOnLoadError(
                            PluginLoadError(PluginLoadError.Kind.HTTP, request.url.toString(), response.statusCode, response.reasonPhrase ?: ""),
                        )
                    }

                    // 証明書のエラーは先へ進ませない（既定と同じく取りやめる）。ページそのものなら知らせる
                    @SuppressLint("WebViewClientOnReceivedSslError")
                    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                        handler.cancel()
                        val failed = error.url ?: ""
                        if (isSamePage(failed, view.url) || isSamePage(failed, url)) {
                            currentOnLoadError(PluginLoadError(PluginLoadError.Kind.SSL, failed, 0, "SSL error ${error.primaryError}"))
                        }
                    }
                }
                if (origin != null) controller.deliverImpl = attachMessageChannel(this, origin) { currentOnMessage(it) }
                controller.evaluate = { js -> evaluateIfOwn(this, origin, js) }
                controller.reloadImpl = { reload() }
                controller.goBackImpl = { if (canGoBack()) { goBack(); true } else false }
                loadUrl(url)
            }
        },
        onRelease = { webView ->
            controller.evaluate = {}
            controller.deliverImpl = null
            controller.reloadImpl = {}
            controller.goBackImpl = { false }
            webView.stopLoading()
            webView.destroy()
        },
    )
}
