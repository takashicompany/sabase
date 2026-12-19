package glass.sabase.plugin

import glass.sabase.bridge.Bridge
import glass.sabase.bridge.GlassCommands
import glass.sabase.platform.platformName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.random.Random

/**
 * プラグインを画面に出さずに動かす。グラスは任意の [GlassCommands]（命令の受け手）につなぐ。
 *
 * - プラグインは使い捨ての出どころで動き、保存データも使い捨て（閉じると消える）。本番のプラグインの保存データには触れない
 * - マイク・カメラ・位置は求められても断る
 * - メインスレッドから使う
 *
 * @param files プラグインのファイル（プラグインのフォルダからのパス → 中身）
 * @param commands グラスへの命令の受け手。グラスからのイベントは commands.events から流れる
 * @param onMessage プラグインから届いたメッセージ（JSON の文字列）。sabera.js の命令は sabase が処理したうえで、全部ここにも渡す
 */
class OffscreenPlugin(
    private val files: Map<String, ByteArray>,
    commands: GlassCommands,
    private val onMessage: (String) -> Unit = {},
    debuggable: Boolean = false,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** この試運転だけの出どころの名前 */
    val label: String = PluginOrigins.label("t", "${Random.nextLong().toULong().toString(36)}")
    private var webView: OffscreenWebView? = null
    private val bridge = Bridge(scope, platformName) { json -> webView?.deliver(json) }

    init {
        PluginOrigins.register(label) { path -> files[path] }
        bridge.setConnection(commands, connected = true, paused = false)
        webView = OffscreenWebView(label, debuggable) { raw ->
            bridge.onMessage(raw)
            onMessage(raw)
        }
    }

    /** entry（プラグインのフォルダからのパス）を開く */
    fun load(entry: String = "index.html") {
        webView?.load(PluginOrigins.url(label, entry))
    }

    /** ページで JS を動かす（結果は受け取らない。返事はプラグインから onMessage で受け取る） */
    fun evaluate(js: String) {
        webView?.evaluate(js)
    }

    /** 閉じる（WebView と保存データを消す） */
    fun close() {
        webView?.destroy()
        webView = null
        scope.cancel()
        PluginOrigins.unregister(label)
    }
}

/** 画面に出さない WebView。label の出どころのファイルだけを配り、保存データは使い捨て */
internal expect class OffscreenWebView(label: String, debuggable: Boolean, onMessage: (String) -> Unit) {
    fun load(url: String)
    fun evaluate(js: String)
    fun deliver(json: String)
    fun destroy()
}
