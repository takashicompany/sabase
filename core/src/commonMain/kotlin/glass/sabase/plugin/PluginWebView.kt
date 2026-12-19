package glass.sabase.plugin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import glass.sabase.bridge.Bridge
import glass.sabase.bridge.GlassEvent
import glass.sabase.platform.SaberaWebView
import glass.sabase.platform.WebViewController
import glass.sabase.runtime.GlassScreenshot
import glass.sabase.runtime.RunningPlugin
import glass.sabase.runtime.SabaseHost
import glass.sabase.runtime.SabaseRuntime

/**
 * プラグインを動かす WebView だけ（枠・見出し・戻るボタンは無い）。アプリの画面の好きな場所に置く。
 *
 * 置いているあいだ:
 * - プラグインと sabase が sabera.js でやりとりする（グラスの命令・イベント・接続状態）。
 *   やりとりできるのはプラグインの出どころのページだけ（外のサイトへ移ったら命令の口は渡さない）
 * - プラグインがグラスを使う（host.glasses の持ち主が「プラグイン」になる）。外すと元に戻る
 * - 外したときに、プラグインが変えたグラスの状態を戻す（Bridge.restoreGlasses）
 * - マイク・カメラ・位置を求められたら host.permissionHandler に尋ねる（答えが無ければ断る）
 *
 * @param onGlassEvent グラスからのイベントをプラグインに届ける前に見る。true を返すとプラグインには届けない
 *   （例: アプリが「2回タップでプラグインを閉じる」と決めたとき）。決めるのはアプリ
 * @param controller 再読み込み・WebView の履歴を戻る。plugin が変わると作り直す
 * @param onLoadError プラグインのページ（いちばん上の枠）が読み込めなかったとき（オフライン・証明書のエラー・
 *   サーバーが 400 以上を返したなど）。理由を出す・もう一度開くのはアプリが決める（例: [PluginWebView] を作り直す）
 */
@Composable
fun PluginWebView(
    plugin: RunningPlugin,
    modifier: Modifier = Modifier,
    controller: WebViewController = remember(plugin) { WebViewController() },
    host: SabaseHost = SabaseRuntime.host,
    onGlassEvent: (GlassEvent) -> Boolean = { false },
    onLoadError: (PluginLoadError) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val glasses = host.glasses
    val filter by rememberUpdatedState(onGlassEvent)
    val loadError by rememberUpdatedState(onLoadError)
    val bridge = remember(plugin) {
        Bridge(
            scope,
            host.platform,
            intercept = { filter(it) },
            onScreenshot = { w, h, pixels, ms -> host.screenshotListener?.invoke(GlassScreenshot(plugin, w, h, pixels, ms)) },
        ) { json -> controller.deliver(json) }
    }
    DisposableEffect(plugin) {
        glasses.pluginStarted(plugin)
        onDispose {
            bridge.restoreGlasses()
            glasses.pluginStopped(plugin)
        }
    }
    LaunchedEffect(bridge) {
        host.link.status.collect { s -> bridge.setConnection(s.commands, connected = s.connected, paused = s.paused) }
    }
    SaberaWebView(
        url = plugin.url,
        controller = controller,
        onMessage = { bridge.onMessage(it) },
        onPermission = { kind, answer ->
            val handler = host.permissionHandler
            if (handler == null) answer(false) else handler.request(plugin, kind, answer)
        },
        onLoadError = { loadError(it) },
        debuggable = host.options.webDebugging,
        modifier = modifier,
    )
}
