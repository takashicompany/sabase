@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package glass.sabase.plugin

import glass.sabase.platform.MessageHandler
import glass.sabase.platform.evaluateIfOwn
import glass.sabase.platform.originUrl
import glass.sabase.platform.pluginConfiguration
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.UIKit.UIApplication
import platform.WebKit.WKWebView
import platform.WebKit.WKWebsiteDataStore

/**
 * 画面に出さない WebView（iOS）。保存データは使い捨て（WKWebsiteDataStore.nonPersistentDataStore）。
 * JS のタイマーが止まらないよう、透明にしてウィンドウの裏に置く。マイク・カメラ・位置は断る。
 */
internal actual class OffscreenWebView actual constructor(
    private val label: String,
    debuggable: Boolean,
    onMessage: (String) -> Unit,
) {
    private val origin = originUrl(label)
    private var webView: WKWebView? = null
    private val handler = MessageHandler(
        origin = { origin },
        onMessage = onMessage,
        onPermission = null,
        reply = { js -> webView?.let { evaluateIfOwn(it, origin, js) } },
    )

    init {
        val config = pluginConfiguration(label, WKWebsiteDataStore.nonPersistentDataStore(), handler)
        val wv = WKWebView(frame = CGRectMake(0.0, 0.0, 390.0, 844.0), configuration = config)
        wv.inspectable = debuggable
        wv.alpha = 0.01
        wv.userInteractionEnabled = false
        @Suppress("DEPRECATION")
        UIApplication.sharedApplication.keyWindow?.insertSubview(wv, atIndex = 0)
        webView = wv
    }

    actual fun load(url: String) {
        NSURL.URLWithString(url)?.let { webView?.loadRequest(NSURLRequest.requestWithURL(it)) }
    }

    actual fun evaluate(js: String) {
        webView?.let { evaluateIfOwn(it, origin, js) }
    }

    actual fun deliver(json: String) = evaluate("window.__saberaReceive && window.__saberaReceive($json);")

    actual fun destroy() {
        val wv = webView ?: return
        webView = null
        wv.stopLoading()
        wv.configuration.userContentController.removeScriptMessageHandlerForName("sabera")
        wv.removeFromSuperview()
    }
}
