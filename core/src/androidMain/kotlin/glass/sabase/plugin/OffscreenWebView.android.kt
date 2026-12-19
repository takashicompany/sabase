package glass.sabase.plugin

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import glass.sabase.platform.appContextOrThrow
import glass.sabase.platform.attachMessageChannel
import glass.sabase.platform.evaluateIfOwn
import glass.sabase.platform.interceptPluginRequest
import glass.sabase.platform.originUrl

/**
 * 画面に出さない WebView（Android）。スマホの画面ほどの大きさでレイアウトだけする。
 * 使い捨ての保存場所（WebView のプロファイル）で動かし、閉じるとプロファイルごと消す。
 * プロファイルに対応しない古い WebView では、使い捨ての出どころの保存データを閉じるときに消す。
 */
@SuppressLint("SetJavaScriptEnabled")
internal actual class OffscreenWebView actual constructor(
    private val label: String,
    debuggable: Boolean,
    onMessage: (String) -> Unit,
) {
    private val context = appContextOrThrow()
    private val webView = WebView(context)
    private val origin = originUrl(label)
    private var toPlugin: ((String) -> Unit)? = null
    private val profile: String? =
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) "sabase-offscreen-$label" else null

    init {
        WebView.setWebContentsDebuggingEnabled(debuggable)
        if (profile != null) {
            ProfileStore.getInstance().getOrCreateProfile(profile)
            WebViewCompat.setProfile(webView, profile)
        }
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        // マイク・カメラ・位置は断る（WebChromeClient の既定は断る）
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                interceptPluginRequest(label, request.url)
        }
        toPlugin = attachMessageChannel(webView, origin, onMessage)
        val w = (390 * context.resources.displayMetrics.density).toInt()
        val h = (844 * context.resources.displayMetrics.density).toInt()
        webView.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        webView.layout(0, 0, w, h)
    }

    actual fun load(url: String) = webView.loadUrl(url)

    actual fun evaluate(js: String) = evaluateIfOwn(webView, origin, js)

    actual fun deliver(json: String) {
        toPlugin?.invoke(json)
    }

    actual fun destroy() {
        webView.stopLoading()
        webView.destroy()
        val name = profile
        if (name != null) {
            // WebView が片付いてからプロファイルを消す
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching { ProfileStore.getInstance().deleteProfile(name) }
            }, 500)
        } else {
            WebStorage.getInstance().deleteOrigin(origin)
        }
    }
}
