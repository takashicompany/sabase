package glass.sabase.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.jigglass.glass.PlatformContext
import glass.sabase.plugin.PluginPermission

/** "android" / "ios"。プラグインの state.host に入る */
expect val platformName: String

/** グラスの接続（GlassConnection.selectAndConnect）に渡す OS の文脈 */
@Composable
expect fun rememberPlatformContext(): PlatformContext

/** グラスとつなぐための OS の許可があるか */
internal expect fun glassPermissionGranted(): Boolean

/** グラスとつなぐための OS の許可を求める */
internal expect suspend fun requestGlassPermission(): glass.sabase.glass.GlassPermission

/** このアプリの OS の設定画面を開く */
internal expect fun openAppSettings()

/** プラグインの出どころの URL の頭。Android は https://sabase-<label>.invalid、iOS は sabase://<label> */
internal expect fun originUrl(label: String): String

/** URL がプラグインの出どころ（[originUrl]）なら、その名前。違えば null */
internal expect fun labelOfUrl(url: String): String?

/** URL の出どころ（scheme://host[:port]）。読めなければ null */
internal fun originOf(url: String): String? {
    val i = url.indexOf("://")
    if (i <= 0) return null
    val rest = url.substring(i + 3)
    val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
    val authority = rest.substring(0, end).substringAfterLast('@')
    if (authority.isEmpty()) return null
    return url.substring(0, i).lowercase() + "://" + authority.lowercase()
}

/** 同梱フォルダ（sabase/）のファイルを読む。無ければ null */
expect fun readBundledBytes(path: String): ByteArray?

/** 同梱フォルダ（sabase/）のテキストファイルを読む。無ければ null */
fun readBundledText(path: String): String? = readBundledBytes(path)?.decodeToString()

/** 小さな設定値の保存（保存した URL など） */
expect class KeyValueStore(context: PlatformContext) {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

/**
 * プラグインを表示する WebView。
 * - 開けるのは plugin の出どころ（[originUrl]）のファイルだけ。他のプラグインの出どころのファイルは配らない
 * - プラグイン → sabase: Android は `window.SaberaNative.postMessage(json)`、iOS は
 *   `window.webkit.messageHandlers.sabera.postMessage(json)`。プラグインの出どころのページ（いちばん上の枠）から
 *   届いたものだけ [onMessage]（メインスレッド）に渡す
 * - sabase → プラグイン: [WebViewController.deliver]。今のページがプラグインの出どころのときだけ届ける
 * - マイク・カメラ・位置を求められたら [onPermission] で尋ね、true のときだけ OS の許可を求めて使わせる
 * - いちばん上の枠のページが読み込めなかったら [onLoadError]（メインスレッド）
 */
@Composable
internal expect fun SaberaWebView(
    url: String,
    controller: WebViewController,
    onMessage: (String) -> Unit,
    onPermission: (PluginPermission, (Boolean) -> Unit) -> Unit,
    onLoadError: (glass.sabase.plugin.PluginLoadError) -> Unit,
    debuggable: Boolean,
    modifier: Modifier = Modifier,
)

/** プラグインの WebView の操作（再読み込み・履歴を戻る）。glass.sabase.plugin.PluginWebView に渡す */
class WebViewController {
    internal var evaluate: (String) -> Unit = {}

    /** sabase → プラグインへ JSON を届ける実体（無ければ evaluate で window.__saberaReceive を呼ぶ） */
    internal var deliverImpl: ((String) -> Unit)? = null
    internal var reloadImpl: () -> Unit = {}
    internal var goBackImpl: () -> Boolean = { false }

    /** sabase → プラグインへ JSON を届ける（メインスレッドから呼ぶ） */
    internal fun deliver(json: String) {
        deliverImpl?.invoke(json) ?: evaluate("window.__saberaReceive && window.__saberaReceive($json);")
    }

    fun reload() = reloadImpl()

    /** WebView の履歴を戻る。戻れなければ false */
    fun goBack(): Boolean = goBackImpl()
}

/**
 * アプリだけが読み書きするデータの置き場（絶対パス）。Android は filesDir/sabase、iOS は Application Support/sabase。
 * プラグインの保存場所・拡張のデータはこの下に置く。
 */
expect fun sabaseDataDir(): String

/** 拡張子から Content-Type を決める */
fun mimeTypeOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
    "html", "htm" -> "text/html; charset=utf-8"
    "js", "mjs" -> "text/javascript; charset=utf-8"
    "css" -> "text/css; charset=utf-8"
    "json" -> "application/json; charset=utf-8"
    "svg" -> "image/svg+xml"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "bmp" -> "image/bmp"
    "ico" -> "image/x-icon"
    "wasm" -> "application/wasm"
    "mp3" -> "audio/mpeg"
    "wav" -> "audio/wav"
    "ogg" -> "audio/ogg"
    "m4a" -> "audio/mp4"
    "woff" -> "font/woff"
    "woff2" -> "font/woff2"
    "ttf" -> "font/ttf"
    "otf" -> "font/otf"
    "mp4" -> "video/mp4"
    "txt", "md" -> "text/plain; charset=utf-8"
    else -> "application/octet-stream"
}
