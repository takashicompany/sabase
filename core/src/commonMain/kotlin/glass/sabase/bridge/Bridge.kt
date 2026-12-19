package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.TimeSource

/**
 * プラグイン（sabera.js）と SDK の橋渡し。
 *
 * - プラグイン→sabase: `{ sabera: 1, kind: "hello" }` / `{ sabera: 1, kind: "call", id, method, args }`
 * - sabase→プラグイン: `{ sabera: 1, kind: "result", id, ok, value?, error? }` / `{ sabera: 1, kind: "event", event, data }`
 *
 * 文字列の JSON を受け取り、文字列の JSON を [send] で返す。メインスレッドから呼ぶこと。
 *
 * @param scope 結果を待つ命令とイベントの購読に使う（画面が閉じたら cancel される scope を渡す）
 * @param host  state イベントの host（"android" / "ios"）
 * @param send  sabase→プラグインの JSON を プラグインへ届ける（`window.__saberaReceive(json)`）
 * @param intercept グラスからのイベントをプラグインに届ける前に見る。true を返すと届けない（届けるかどうかはアプリが決める）
 * @param onScreenshot グラスの画面を取れたとき（captureScreenshot）に、元のデータのまま知らせる（幅・高さ・画素・かかったミリ秒）
 */
class Bridge(
    private val scope: CoroutineScope,
    private val host: String,
    private val intercept: (GlassEvent) -> Boolean = { false },
    private val onScreenshot: (width: Int, height: Int, pixels: ByteArray, tookMs: Long) -> Unit = { _, _, _, _ -> },
    private val send: (String) -> Unit,
) {
    private var commands: GlassCommands? = null
    private var eventsJob: Job? = null
    private var connected = false
    private var paused = false
    private var batteryLevel: Int? = null
    private var charging: Boolean? = null

    /** キャンバスの見える範囲（つないだときにグラスの設定を読んで決める。つながりが変わったら読み直す） */
    private var visible: VisibleCanvas? = null

    /** プラグインがグラスに送った命令の名前（閉じるときに元に戻すため） */
    private val touched = mutableSetOf<String>()

    /** グラスとの接続状態が変わったら呼ぶ。commands は接続中だけ渡す */
    fun setConnection(commands: GlassCommands?, connected: Boolean, paused: Boolean) {
        val changed = connected != this.connected || paused != this.paused
        if (commands !== this.commands) {
            eventsJob?.cancel()
            eventsJob = null
            this.commands = commands
            if (commands != null) {
                eventsJob = scope.launch {
                    commands.events.collect { onGlassEvent(it) }
                }
            }
        }
        val readNow = (commands != null && connected && !paused) && (changed || visible == null)
        if (changed) visible = null
        this.connected = connected
        this.paused = paused
        if (readNow) {
            val c = commands!!
            scope.launch {
                val v = runCatching { visibleCanvasFor(c) }.getOrNull() ?: return@launch
                if (this@Bridge.commands === c) emit("visibleCanvas", v.toJson())
            }
        }
        if (changed) {
            // state の connected と同じ意味（命令が届くか）にする。一時停止中は connected: false, paused: true
            emit("connection", buildJsonObject {
                put("connected", connected && !paused)
                put("paused", paused)
            })
        }
    }

    private fun onGlassEvent(event: GlassEvent) {
        when (event.name) {
            "battery" -> batteryLevel = event.data["level"]?.jsonPrimitive?.intOrNull
            "charging" -> charging = (event.data["charging"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
        }
        // 一時停止中・未接続のときは入力を流さない（シミュレーターと同じ）
        if (!connected || paused) return
        if (intercept(event)) return
        emit(event.name, event.data)
    }

    fun emit(event: String, data: JsonObject) {
        send(
            buildJsonObject {
                put("sabera", PROTOCOL)
                put("kind", "event")
                put("event", event)
                put("data", data)
            }.toString(),
        )
    }

    fun stateSnapshot(): JsonObject = buildJsonObject {
        put("connected", connected && !paused)
        put("paused", paused)
        put("batteryLevel", batteryLevel)
        put("charging", charging)
        put("firmware", JsonNull)
        put("host", host)
    }

    /** プラグインから届いた JSON 文字列を処理する */
    fun onMessage(json: String) {
        val msg = try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return
        if (msg["sabera"]?.jsonPrimitive?.intOrNull != PROTOCOL) return
        when (msg["kind"]?.jsonPrimitive?.content) {
            "hello" -> emit("state", stateSnapshot())
            "call" -> onCall(msg)
        }
    }

    private fun onCall(msg: JsonObject) {
        val id = msg["id"] ?: JsonNull
        val method = (msg["method"] as? JsonPrimitive)?.content ?: ""
        val args = (msg["args"] as? JsonObject).asArgs()

        val sync = SYNC_METHODS[method]
        val awaited = AWAITED_METHODS[method]
        if (sync == null && awaited == null) {
            reply(id, ok = false, error = "unknown method: $method")
            return
        }
        // 未接続・一時停止中は SDK に渡さず捨てる（引数の誤りだけは知らせる）
        val target = commands.takeIf { connected && !paused }
        if (sync != null) {
            try {
                val call = sync(args)
                if (target != null) {
                    call(target)
                    touched += method
                }
                reply(id, ok = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reply(id, ok = false, error = e.message ?: e::class.simpleName ?: "error")
            }
            return
        }
        val call = try {
            awaited!!.prepare(args)
        } catch (e: Exception) {
            reply(id, ok = false, error = e.message ?: "error")
            return
        }
        if (target == null) {
            val offline = awaited.offline
            if (offline == null) {
                reply(id, ok = false, error = if (paused) "グラスが一時停止中（他のアプリに譲っている）" else "グラスが未接続")
            } else {
                reply(id, ok = true, value = offline)
            }
            return
        }
        scope.launch {
            try {
                reply(id, ok = true, value = call(target, this@Bridge))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reply(id, ok = false, error = e.message ?: e::class.simpleName ?: "error")
            }
        }
    }

    /**
     * プラグインが変えたグラスの状態を戻す（プラグインを閉じるときに呼ぶ）。
     * IMU・マイクの送信を止め、開いたマイクを閉じ、アニメーション・キャンバス・分割レイアウトを閉じ、
     * 画面をホームに戻す。ホーム画面の配置（sendHomeLayout など）は利用者の設定として残す。
     * 接続していなければ何もしない。戻した命令の名前を返す
     */
    fun restoreGlasses(): List<String> {
        val c = commands.takeIf { connected && !paused } ?: return emptyList()
        val t = touched.toSet()
        touched.clear()
        val done = mutableListOf<String>()
        fun run(name: String, f: (GlassCommands) -> Unit) {
            runCatching { f(c) }.onSuccess { done += name }
        }
        if ("startImuData" in t) run("stopImuData") { it.stopImuData() }
        if ("startMicStreaming" in t) run("stopMicStreaming") { it.stopMicStreaming() }
        if ("openGlassMic" in t) run("closeGlassMic") { it.closeGlassMic() }
        if ("startCanvasAnimation" in t) run("stopCanvasAnimation") { it.stopCanvasAnimation() }
        if ("startHomeLayoutAnimation" in t) run("stopHomeLayoutAnimation") { it.stopHomeLayoutAnimation() }
        if (t.any { it in CANVAS_METHODS }) run("closeCanvas") { it.closeCanvas() }
        if (t.any { it == "sendLayout" || it == "sendLayoutTexts" }) run("closeLayout") { it.closeLayout() }
        if (t.any { it in SCREEN_METHODS }) run("enterHomePage") { it.enterHomePage() }
        return done
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun capture(c: GlassCommands): JsonElement {
        val mark = TimeSource.Monotonic.markNow()
        val pixels = c.captureScreenshot()
            ?: throw ScreenCaptureException("グラスの表示が安定せず取れなかった（3 回試した）。止まった画面で取り直す")
        val ms = mark.elapsedNow().inWholeMilliseconds
        if (pixels.size != SCREENSHOT_WIDTH * SCREENSHOT_HEIGHT) {
            throw ScreenCaptureException("画面のデータの大きさが ${pixels.size} バイト（640×480 = 307200 のはず）")
        }
        runCatching { onScreenshot(SCREENSHOT_WIDTH, SCREENSHOT_HEIGHT, pixels, ms) }
        return buildJsonObject {
            put("width", SCREENSHOT_WIDTH)
            put("height", SCREENSHOT_HEIGHT)
            put("format", "green8")
            put("pixels", Base64.encode(pixels))
            put("tookMs", ms)
        }
    }

    private fun reply(id: JsonElement, ok: Boolean, value: JsonElement? = null, error: String? = null) {
        send(
            buildJsonObject {
                put("sabera", PROTOCOL)
                put("kind", "result")
                put("id", id)
                put("ok", ok)
                if (value != null) put("value", value)
                if (error != null) put("error", error)
            }.toString(),
        )
    }

    /**
     * 見える範囲（読んでいなければグラスの設定を読む。読めなければ 576×360 全体で source = "default"）。
     * 読めたときだけ覚える（読めなかったときは、次に聞かれたときにまた読む）
     */
    private suspend fun visibleCanvasFor(c: GlassCommands): VisibleCanvas {
        visible?.let { return it }
        val v = GlassSettings.visibleCanvas(c.readSettings())
        if (commands === c && v.source == "settings") visible = v
        return v
    }

    /** offline: 未接続のときに返す値。null なら未接続はエラーにする */
    private class Awaited(
        val offline: JsonElement?,
        val prepare: (Args) -> (suspend (GlassCommands, Bridge) -> JsonElement),
    )

    companion object {
        const val PROTOCOL = 1

        /** captureScreenshot の画像の大きさ（SDK の決まり。グラスの表示全体） */
        const val SCREENSHOT_WIDTH = 640
        const val SCREENSHOT_HEIGHT = 480

        private val CANVAS_METHODS = setOf(
            "sendCanvas", "sendCanvasElements", "sendCanvasImage", "startCanvasAnimation", "sendCanvasAnimationFrame",
        )

        /** グラスの画面を切り替える・画面に出す命令（閉じるときにホームへ戻す） */
        private val SCREEN_METHODS = CANVAS_METHODS + setOf(
            "enterEmptyScreenPage", "enterImageDisplayPage", "enterTeleprompterPage", "enterTranslatePage",
            "enterAiChatPage", "enterNavigationPage", "enterGlassAngleAdjustmentPage", "enterImuDebugPage",
            "sendEmptyScreenContent", "sendImage", "sendLayout", "sendLayoutTexts", "sendTeleprompterContent",
            "sendTeleprompterLine", "sendTranslateContent", "sendAiChatSenderText", "sendAiChatText", "sendNavi",
            "sendNaviLargeImage", "sendAdjust",
        )

        /** sabera.js が呼ぶメソッドのうち、投げっぱなしのもの。引数を読んで「グラスに渡す処理」を返す */
        private val SYNC_METHODS: Map<String, (Args) -> ((GlassCommands) -> Unit)> = mapOf(
            // 画面遷移
            "enterHomePage" to { _ -> { it.enterHomePage() } },
            "enterEmptyScreenPage" to { _ -> { it.enterEmptyScreenPage() } },
            "enterImageDisplayPage" to { _ -> { it.enterImageDisplayPage() } },
            "enterTeleprompterPage" to { _ -> { it.enterTeleprompterPage() } },
            "enterTranslatePage" to { _ -> { it.enterTranslatePage() } },
            "enterAiChatPage" to { _ -> { it.enterAiChatPage() } },
            "enterNavigationPage" to { _ -> { it.enterNavigationPage() } },
            "enterGlassAngleAdjustmentPage" to { _ -> { it.enterGlassAngleAdjustmentPage() } },
            "enterImuDebugPage" to { _ -> { it.enterImuDebugPage() } },

            // 汎用テキスト・画像
            "sendEmptyScreenContent" to { a ->
                val content = a.string("content")
                ({ it.sendEmptyScreenContent(content) })
            },
            "sendImage" to { a ->
                val img = a.image()
                ({ it.sendImage(img.width, img.height, img.grayscale) })
            },

            // 分割レイアウト
            "sendLayout" to { a ->
                val mode = a.enum<CommandManager.LayoutMode>("mode")
                val texts = a.intKeyedTexts("texts")
                ({ it.sendLayout(mode, texts) })
            },
            "sendLayoutTexts" to { a ->
                val texts = a.intKeyedTexts("texts")
                ({ it.sendLayoutTexts(texts) })
            },
            "closeLayout" to { _ -> { it.closeLayout() } },

            // 自由配置キャンバス
            "sendCanvas" to { a ->
                val elements = canvasElements(a)
                ({ it.sendCanvas(elements) })
            },
            "sendCanvasElements" to { a ->
                val elements = canvasElements(a)
                ({ it.sendCanvasElements(elements) })
            },
            "sendCanvasImage" to { a ->
                val id = a.int("id")
                val x = a.int("x")
                val y = a.int("y")
                val img = a.image()
                ({ it.sendCanvasImage(id, x, y, img.width, img.height, img.grayscale) })
            },
            "removeCanvasImage" to { a ->
                val id = a.int("id")
                ({ it.removeCanvasImage(id) })
            },
            "clearCanvas" to { _ -> { it.clearCanvas() } },
            "closeCanvas" to { _ -> { it.closeCanvas() } },
            "startCanvasAnimation" to { a ->
                val x = a.int("x")
                val y = a.int("y")
                val w = a.int("width")
                val h = a.int("height")
                val interval = a.int("intervalMs")
                ({ it.startCanvasAnimation(x, y, w, h, interval) })
            },
            "sendCanvasAnimationFrame" to { a ->
                val img = a.image()
                ({ it.sendCanvasAnimationFrame(img.width, img.height, img.grayscale) })
            },
            "stopCanvasAnimation" to { _ -> { it.stopCanvasAnimation() } },

            // テレプロンプター
            "sendTeleprompterContent" to { a ->
                val content = a.string("content")
                val percent = a.intOrNull("percent")
                ({ it.sendTeleprompterContent(content, percent) })
            },
            "sendTeleprompterLine" to { a ->
                val text = a.string("text")
                val percent = a.int("percent")
                val scrollUp = a.bool("scrollUp")
                ({ it.sendTeleprompterLine(text, percent, scrollUp) })
            },
            "sendTeleprompterStatus" to { a ->
                val status = a.enum<CommandManager.TeleprompterStatus>("status")
                val mode = a.enum<CommandManager.TeleprompterMode>("mode")
                ({ it.sendTeleprompterStatus(status, mode) })
            },
            "sendTeleprompterTime" to { a ->
                val time = a.string("time")
                ({ it.sendTeleprompterTime(time) })
            },
            "clearInscriptionText" to { _ -> { it.clearInscriptionText() } },

            // 翻訳
            "sendTranslateLanguage" to { a ->
                val source = a.string("source")
                val target = a.string("target")
                ({ it.sendTranslateLanguage(source, target) })
            },
            "sendTranslateContent" to { a ->
                val content = a.string("content")
                ({ it.sendTranslateContent(content) })
            },

            // AI チャット
            "sendAiChatLanguage" to { a ->
                val code = a.string("languageCode")
                ({ it.sendAiChatLanguage(code) })
            },
            "sendAiChatSenderText" to { a ->
                val sender = a.enum<CommandManager.AiChatSender>("sender")
                val text = a.string("text")
                val model = a.enumOrNull<CommandManager.AiChatModel>("model")
                ({ it.sendAiChatSenderText(sender, text, model) })
            },
            "sendAiChatSenderStatus" to { a ->
                val sender = a.enum<CommandManager.AiChatSender>("sender")
                val status = a.enum<CommandManager.AiChatStatus>("status")
                val model = a.enumOrNull<CommandManager.AiChatModel>("model")
                ({ it.sendAiChatSenderStatus(sender, status, model) })
            },
            "sendAiChatText" to { a ->
                val text = a.string("text")
                ({ it.sendAiChatText(text) })
            },
            "sendAiChatStatus" to { a ->
                val status = a.enum<CommandManager.AiChatStatus>("status")
                ({ it.sendAiChatStatus(status) })
            },
            "clearAiChat" to { _ -> { it.clearAiChat() } },

            // ナビ
            "sendNaviLanguage" to { a ->
                val code = a.string("languageCode")
                ({ it.sendNaviLanguage(code) })
            },
            "sendNaviStatus" to { a ->
                val status = a.enum<CommandManager.NaviStatus>("status")
                ({ it.sendNaviStatus(status) })
            },
            "sendNavi" to { a ->
                val icon = a.enum<CommandManager.ManeuverIcon>("maneuverIcon")
                val instruction = a.stringOrNull("instructionText") ?: ""
                val distance = a.stringOrNull("distanceText") ?: ""
                val eta = a.stringOrNull("estimatedArrivalText") ?: ""
                val timeAndDistance = a.stringOrNull("timeAndDistanceText") ?: ""
                val map = a.objOrNull("map")?.image()
                ({ it.sendNavi(icon, instruction, distance, eta, timeAndDistance, map?.width, map?.height, map?.grayscale) })
            },
            "sendNaviLargeImage" to { a ->
                val img = a.image()
                ({ it.sendNaviLargeImage(img.width, img.height, img.grayscale) })
            },
            "sendNaviCourse" to { a ->
                val deg = a.double("courseDegrees")
                ({ it.sendNaviCourse(deg) })
            },

            // 通知・ホーム
            "sendMessage" to { a ->
                val name = a.stringOrNull("name") ?: ""
                val title = a.stringOrNull("title") ?: ""
                val time = a.long("time")
                // 公式: time は Unix 時刻の秒（ミリ秒を渡すとグラスの時刻表示が壊れる）。ミリ秒らしい値は失敗にする
                if (time !in 0..MAX_EPOCH_SECONDS) {
                    throw BridgeArgumentException("sendMessage: time は Unix 時刻の秒（Date.now() はミリ秒なので 1000 で割る）: $time")
                }
                val text = a.stringOrNull("text") ?: ""
                ({ it.sendMessage(name, title, time, text) })
            },
            "syncNotificationCount" to { a ->
                val count = a.int("count")
                ({ it.syncNotificationCount(count) })
            },
            "syncTime" to { _ -> { it.syncTime() } },
            "syncWeather" to { a ->
                val type = a.enum<CommandManager.WeatherType>("type")
                val value = a.int("value")
                // 公式の Bluetooth コマンド仕様（0x0B 天気同期）: 気温は「摂氏の整数値 + 273（2 バイト）」で送る。
                // プラグインは摂氏で渡し、ここで 273 を足して SDK の syncWeather に渡す
                val sent = if (type == CommandManager.WeatherType.TEMPERATURE) {
                    if (value !in MIN_CELSIUS..MAX_CELSIUS) {
                        throw BridgeArgumentException("syncWeather: 気温は摂氏の整数（$MIN_CELSIUS〜$MAX_CELSIUS）: $value")
                    }
                    value + KELVIN_OFFSET
                } else {
                    value
                }
                ({ it.syncWeather(type, sent) })
            },

            // ホーム画面の配置・コンテンツ（SDK 1.2.0）
            "requestHomeLayout" to { _ -> { it.requestHomeLayout() } },
            "sendHomeLayout" to { a ->
                val placements = a.array("placements").map { p ->
                    HomeLayoutPlacement(p.string("key"), p.int("x"), p.int("y"), p.bool("visible", default = true))
                }
                ({ it.sendHomeLayout(placements) })
            },
            "resetHomeLayout" to { _ -> { it.resetHomeLayout() } },
            "clearHomeLayoutContent" to { _ -> { it.clearHomeLayoutContent() } },
            "sendHomeLayoutImage" to { a ->
                val id = a.int("id")
                val x = a.int("x")
                val y = a.int("y")
                val img = a.image()
                ({ it.sendHomeLayoutImage(id, x, y, img.width, img.height, img.grayscale) })
            },
            "removeHomeLayoutImage" to { a ->
                val id = a.int("id")
                ({ it.removeHomeLayoutImage(id) })
            },
            "sendHomeLayoutText" to { a ->
                val id = a.int("id")
                val font = a.string("font")
                val x = a.int("x")
                val y = a.int("y")
                val w = a.int("width")
                val h = a.int("height")
                val text = a.string("text")
                ({ it.sendHomeLayoutText(id, font, x, y, w, h, text) })
            },
            "removeHomeLayoutText" to { a ->
                val id = a.int("id")
                ({ it.removeHomeLayoutText(id) })
            },
            "startHomeLayoutAnimation" to { a ->
                val x = a.int("x")
                val y = a.int("y")
                val w = a.int("width")
                val h = a.int("height")
                val interval = a.int("intervalMs")
                ({ it.startHomeLayoutAnimation(x, y, w, h, interval) })
            },
            "stopHomeLayoutAnimation" to { _ -> { it.stopHomeLayoutAnimation() } },

            // 調整
            "sendAdjust" to { a ->
                val status = a.enum<CommandManager.AdjustStatus>("status")
                val type = a.enum<CommandManager.AdjustImageType>("imageType")
                ({ it.sendAdjust(status, type) })
            },
            "sendWakeupTiltThreshold" to { a ->
                val deg = a.int("degrees")
                ({ it.sendWakeupTiltThreshold(deg) })
            },

            // センサー・マイク・状態
            "startImuData" to { _ -> { it.startImuData() } },
            "stopImuData" to { _ -> { it.stopImuData() } },
            "openGlassMic" to { _ -> { it.openGlassMic() } },
            "closeGlassMic" to { _ -> { it.closeGlassMic() } },
            "startMicStreaming" to { _ -> { it.startMicStreaming() } },
            "stopMicStreaming" to { _ -> { it.stopMicStreaming() } },
            "requestSystemStatus" to { _ -> { it.requestSystemStatus() } },
        )

        /** SDK の suspend 関数。グラスに届いてから value に結果を入れて返す。offline は未接続のときの値 */
        private val AWAITED_METHODS: Map<String, Awaited> = mapOf(
            "readSettings" to Awaited(null) { _ ->
                ({ it, _ -> it.readSettings() ?: throw IllegalStateException("グラスの設定を読めなかった") })
            },
            "getVisibleCanvas" to Awaited(VisibleCanvas.FULL.toJson()) { _ ->
                ({ it, b -> b.visibleCanvasFor(it).toJson() })
            },
            "transferHomeLayoutImage" to Awaited(JsonPrimitive(false)) { a ->
                val id = a.int("id")
                val x = a.int("x")
                val y = a.int("y")
                val img = a.image()
                ({ it, _ -> JsonPrimitive(it.transferHomeLayoutImage(id, x, y, img.width, img.height, img.grayscale)) })
            },
            "sendHomeLayoutAnimationFrame" to Awaited(JsonPrimitive("BUSY")) { a ->
                val img = a.image()
                val interval = a.intOrNull("intervalMs") ?: DEFAULT_FRAME_RETRY_INTERVAL_MS
                val retries = a.intOrNull("maxBusyRetries")
                ({ it, _ -> JsonPrimitive(it.sendHomeLayoutAnimationFrame(img.width, img.height, img.grayscale, interval, retries)) })
            },
            // グラスの表示を 1 枚取る（SDK 1.3.1）。未接続はエラー
            "captureScreenshot" to Awaited(null) { _ ->
                { c, bridge -> bridge.capture(c) }
            },
        )

        /** sendHomeLayoutAnimationFrame で intervalMs を省いたときの再送間隔（シミュレーターと同じ） */
        const val DEFAULT_FRAME_RETRY_INTERVAL_MS = 50

        /** syncWeather の気温（摂氏）に足してグラスへ送る値（Bluetooth コマンド仕様 0x0B: 摂氏の整数値 + 273） */
        const val KELVIN_OFFSET = 273

        /** syncWeather の気温（摂氏）の範囲。送る値（+273）が 2 バイトの符号なしに収まるように */
        const val MIN_CELSIUS = -273
        const val MAX_CELSIUS = 65535 - KELVIN_OFFSET

        /** これより大きい sendMessage の time はミリ秒を渡したとみなす（秒なら西暦 5000 年を超える） */
        const val MAX_EPOCH_SECONDS = 99_999_999_999L

        /** sabera.js が呼べるメソッドの一覧 */
        val methods: Set<String> get() = SYNC_METHODS.keys + AWAITED_METHODS.keys

        private fun canvasElements(a: Args): List<CommandManager.CanvasElement> =
            a.array("elements").map { e ->
                CommandManager.CanvasElement(
                    id = e.int("id"),
                    x = e.int("x"),
                    y = e.int("y"),
                    width = e.int("width"),
                    height = e.int("height"),
                    text = e.stringOrNull("text") ?: "",
                )
            }
    }
}
