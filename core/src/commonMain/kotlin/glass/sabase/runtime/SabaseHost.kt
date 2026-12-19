package glass.sabase.runtime

import glass.sabase.glass.GlassConnection
import glass.sabase.platform.platformName
import glass.sabase.platform.sabaseDataDir
import glass.sabase.plugin.PluginPermissionHandler
import glass.sabase.store.PluginStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * アプリが sabase に渡す設定。
 * @param webDebugging プラグインの WebView を開発ツール（Android の chrome://inspect、iOS の Web インスペクタ）から
 *   調べられるようにするか。開発用のビルドだけ true にする
 * @param wrapGlassLink グラスとのつながりをアプリが包む口（開発用のビルドだけで使う。例: グラスへの命令を PC にも写す）。
 *   本来のつながりを受け取り、代わりに使うつながりを返す。null なら包まない
 * @param screenCapture グラスの画面の取得（プラグインの sabera.captureScreenshot）を使えるようにするか。
 *   true にすると、SDK を開発向け（setProd(false)）にして接続のときにグラスのログを購読する（SDK の決まり）。
 *   ログの購読中はグラスが深いスリープに入らない。取得には開発ファームウェア（CONFIG_APP_SCREEN_CAPTURE=y）も要る。
 *   接続したあとで変えても効かない（つなぎ直す）
 */
data class SabaseOptions(
    val webDebugging: Boolean = false,
    val wrapGlassLink: ((link: GlassLink, scope: CoroutineScope) -> GlassLink)? = null,
    val screenCapture: Boolean = false,
)

/** プラグインが取ったグラスの画面（[SabaseHost.screenshotListener] に渡す）。pixels は 1 画素 1 バイトの元のデータのまま */
class GlassScreenshot(val plugin: RunningPlugin, val width: Int, val height: Int, val pixels: ByteArray, val tookMs: Long)

/**
 * 動いている sabase。画面は持たない。アプリと拡張は、ここから sabase の機能を使う。
 *
 * @param link グラスとのつながり（プラグインの WebView と [glasses] が使う）
 * @param connection 接続の操作と状態（アプリの接続の画面・プラグインの WebView が使う）。テストでは null
 */
class SabaseHost(
    val platform: String,
    val fileSystem: FileSystem,
    val dataDir: Path,
    val link: GlassLink,
    val connection: GlassConnection?,
    extensions: List<SabaseExtension>,
    val scope: CoroutineScope,
    clock: () -> Long,
    val options: SabaseOptions = SabaseOptions(),
) {
    val extensions: List<SabaseExtension> = extensions.toList()

    /** 端末で作ったプラグインの保存場所。一覧は store.plugins、動かすときは [storedPlugin] */
    val store = PluginStore(fileSystem, dataDir / "store", clock)

    /** プラグインの外からグラスを使う口（プラグインが動いていないとき） */
    val glasses = GlassAccess(link, scope)

    /**
     * プラグインがスマホのマイク・カメラ・位置を求めたときに、使ってよいかをアプリに尋ねる口。
     * アプリが利用者に確かめて答える。null（アプリが答えない）なら断る。
     */
    var permissionHandler: PluginPermissionHandler? = null

    /**
     * プラグインがグラスの画面を取ったとき（sabera.captureScreenshot が成功したとき）に呼ぶ。
     * 保存するかどうかはアプリが決める（例: 開発用のアプリがファイルに残す）。null なら何もしない。メインスレッドで呼ぶ
     */
    var screenshotListener: ((GlassScreenshot) -> Unit)? = null

    private var started = false

    init {
        val ids = extensions.map { it.id }
        require(ids.size == ids.toSet().size) { "拡張の id が重なっている: $ids" }
        ids.forEach { require(PluginStore.isValidId(it)) { "拡張の id に使えない文字がある: $it" } }
    }

    fun extension(id: String): SabaseExtension? = extensions.firstOrNull { it.id == id }

    /** 拡張ごとのデータの置き場（無ければ作る） */
    fun extensionDataDir(extensionId: String): Path {
        val p = dataDir / "ext" / extensionId
        fileSystem.createDirectories(p)
        return p
    }

    /** 保存したプラグインを動かすときに渡すもの（[glass.sabase.plugin.PluginWebView] に渡す）。無ければ null */
    fun storedPlugin(id: String): RunningPlugin? = store.toPlugin(id)

    /** 拡張の onStart を順に呼ぶ（1回だけ） */
    fun start() {
        if (started) return
        started = true
        extensions.forEach { it.onStart(this) }
    }
}

/** GlassConnection をつなぎにする */
class ConnectionLink(connection: GlassConnection, scope: CoroutineScope) : GlassLink {
    override val status: StateFlow<GlassLinkStatus> =
        combine(connection.client, connection.isPaused) { c, p -> GlassLinkStatus(c?.let { connection.commandsFor(it) }, c != null, p) }
            .stateIn(scope, SharingStarted.Eagerly, GlassLinkStatus(null, connected = false, paused = false))
}

/**
 * アプリに1つの sabase。アプリが起動時に始める（Android は SabaseAndroid.start、iOS は Sabase.setUp）。
 */
object SabaseRuntime {
    private var current: SabaseHost? = null

    val isStarted: Boolean get() = current != null

    val host: SabaseHost get() = current ?: error("sabase が始まっていない（SabaseAndroid.start / Sabase.setUp を先に呼ぶ）")

    /** 1回目だけ有効。2回目以降は最初の host を返す */
    @OptIn(ExperimentalTime::class)
    fun start(connection: GlassConnection, extensions: List<SabaseExtension>, options: SabaseOptions = SabaseOptions()): SabaseHost {
        current?.let { return it }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val base = ConnectionLink(connection, scope)
        val host = SabaseHost(
            platform = platformName,
            fileSystem = FileSystem.SYSTEM,
            dataDir = sabaseDataDir().toPath(),
            link = options.wrapGlassLink?.invoke(base, scope) ?: base,
            connection = connection,
            extensions = extensions,
            scope = scope,
            clock = { Clock.System.now().toEpochMilliseconds() },
            options = options,
        )
        current = host
        host.start()
        return host
    }
}
