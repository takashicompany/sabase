package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import app.jigglass.glass.GlassClient
import app.jigglass.glass.GlassNormalNotifyCallback
import app.jigglass.glass.GlassScreenshotTimeoutException
import app.jigglass.glass.captureScreenshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64

/** SDK の CommandManager へそのまま渡す実装。client があれば画面の取得（captureScreenshot）もできる */
class SdkGlassCommands(private val cm: CommandManager, private val client: GlassClient? = null) : GlassCommands {

    override val events: Flow<GlassEvent> = merge(
        cm.gestureEvents.map { GlassEvent("gesture", buildJsonObject { put("type", it.name) }) },
        cm.imuData.map { d ->
            GlassEvent(
                "imu",
                buildJsonObject {
                    put("timestampMs", d.timestampMs)
                    put("accelXMilliG", d.accelXMilliG)
                    put("accelYMilliG", d.accelYMilliG)
                    put("accelZMilliG", d.accelZMilliG)
                    put("gyroXDps", d.gyroXDps)
                    put("gyroYDps", d.gyroYDps)
                    put("gyroZDps", d.gyroZDps)
                    put("pitchDegrees", d.pitchDegrees)
                    put("yawDegrees", d.yawDegrees)
                },
            )
        },
        cm.micAudio.map { GlassEvent("mic", buildJsonObject { put("pcm", Base64.encode(it)) }) },
        cm.batteryLevel.filterNotNull().map { GlassEvent("battery", buildJsonObject { put("level", it) }) },
        cm.charging.filterNotNull().map { GlassEvent("charging", buildJsonObject { put("charging", it) }) },
        homeLayoutEvents(cm),
    )

    override fun enterHomePage() = cm.enterHomePage()
    override fun enterEmptyScreenPage() = cm.enterEmptyScreenPage()
    override fun enterImageDisplayPage() = cm.enterImageDisplayPage()
    override fun enterTeleprompterPage() = cm.enterTeleprompterPage()
    override fun enterTranslatePage() = cm.enterTranslatePage()
    override fun enterAiChatPage() = cm.enterAiChatPage()
    override fun enterNavigationPage() = cm.enterNavigationPage()
    override fun enterGlassAngleAdjustmentPage() = cm.enterGlassAngleAdjustmentPage()
    override fun enterImuDebugPage() = cm.enterImuDebugPage()

    override fun sendEmptyScreenContent(content: String) = cm.sendEmptyScreenContent(content)
    override fun sendImage(width: Int, height: Int, grayscale: ByteArray) = cm.sendImage(width, height, grayscale)

    override fun sendLayout(mode: CommandManager.LayoutMode, texts: Map<Int, String>) = cm.sendLayout(mode, texts)
    override fun sendLayoutTexts(texts: Map<Int, String>) = cm.sendLayoutTexts(texts)
    override fun closeLayout() = cm.closeLayout()

    override fun sendCanvas(elements: List<CommandManager.CanvasElement>) = cm.sendCanvas(elements)
    override fun sendCanvasElements(elements: List<CommandManager.CanvasElement>) = cm.sendCanvasElements(elements)
    override fun sendCanvasImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray) =
        cm.sendCanvasImage(id, x, y, width, height, grayscale)
    override fun removeCanvasImage(id: Int) = cm.removeCanvasImage(id)
    override fun clearCanvas() = cm.clearCanvas()
    override fun closeCanvas() = cm.closeCanvas()
    override fun startCanvasAnimation(x: Int, y: Int, width: Int, height: Int, intervalMs: Int) =
        cm.startCanvasAnimation(x, y, width, height, intervalMs)
    override fun sendCanvasAnimationFrame(width: Int, height: Int, grayscale: ByteArray) =
        cm.sendCanvasAnimationFrame(width, height, grayscale)
    override fun stopCanvasAnimation() = cm.stopCanvasAnimation()

    override fun sendTeleprompterContent(content: String, percent: Int?) {
        if (percent == null) cm.sendTeleprompterContent(content) else cm.sendTeleprompterContent(content, percent)
    }
    override fun sendTeleprompterLine(text: String, percent: Int, scrollUp: Boolean) =
        cm.sendTeleprompterLine(text, percent, scrollUp)
    override fun sendTeleprompterStatus(
        status: CommandManager.TeleprompterStatus,
        mode: CommandManager.TeleprompterMode,
    ) = cm.sendTeleprompterStatus(status, mode)
    override fun sendTeleprompterTime(time: String) = cm.sendTeleprompterTime(time)
    override fun clearInscriptionText() = cm.clearInscriptionText()

    override fun sendTranslateLanguage(source: String, target: String) = cm.sendTranslateLanguage(source, target)
    override fun sendTranslateContent(content: String) = cm.sendTranslateContent(content)

    override fun sendAiChatLanguage(languageCode: String) = cm.sendAiChatLanguage(languageCode)
    override fun sendAiChatSenderText(
        sender: CommandManager.AiChatSender,
        text: String,
        model: CommandManager.AiChatModel?,
    ) = cm.sendAiChatSenderText(sender, text, model)
    override fun sendAiChatSenderStatus(
        sender: CommandManager.AiChatSender,
        status: CommandManager.AiChatStatus,
        model: CommandManager.AiChatModel?,
    ) = cm.sendAiChatSenderStatus(sender, status, model)
    override fun sendAiChatText(text: String) = cm.sendAiChatText(text)
    override fun sendAiChatStatus(status: CommandManager.AiChatStatus) = cm.sendAiChatStatus(status)
    override fun clearAiChat() = cm.clearAiChat()

    override fun sendNaviLanguage(languageCode: String) = cm.sendNaviLanguage(languageCode)
    override fun sendNaviStatus(status: CommandManager.NaviStatus) = cm.sendNaviStatus(status)
    override fun sendNavi(
        maneuverIcon: CommandManager.ManeuverIcon,
        instructionText: String,
        distanceText: String,
        estimatedArrivalText: String,
        timeAndDistanceText: String,
        bitmapWidth: Int?,
        bitmapHeight: Int?,
        grayscale: ByteArray?,
    ) = cm.sendNavi(
        maneuverIcon,
        instructionText,
        distanceText,
        estimatedArrivalText,
        timeAndDistanceText,
        bitmapWidth,
        bitmapHeight,
        grayscale,
    )
    override fun sendNaviLargeImage(width: Int, height: Int, grayscale: ByteArray) =
        cm.sendNaviLargeImage(width, height, grayscale)
    override fun sendNaviCourse(courseDegrees: Double) = cm.sendNaviCourse(courseDegrees)

    override fun sendMessage(name: String, title: String, time: Long, text: String) =
        cm.sendMessage(name, title, time, text)
    override fun syncNotificationCount(count: Int) = cm.syncNotificationCount(count)
    override fun syncTime() = cm.syncTime()
    override fun syncWeather(type: CommandManager.WeatherType, value: Int) = cm.syncWeather(type, value)

    override fun requestHomeLayout() = cm.requestHomeLayout()
    override fun sendHomeLayout(placements: List<HomeLayoutPlacement>) = sendHomeLayoutPlatform(cm, placements)
    override fun resetHomeLayout() = cm.resetHomeLayout()
    override fun clearHomeLayoutContent() = cm.clearHomeLayoutContent()
    override fun sendHomeLayoutImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray) =
        cm.sendHomeLayoutImage(id, x, y, width, height, grayscale)
    override suspend fun transferHomeLayoutImage(
        id: Int,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        grayscale: ByteArray,
    ): Boolean = cm.transferHomeLayoutImage(id, x, y, width, height, grayscale)
    override fun removeHomeLayoutImage(id: Int) = cm.removeHomeLayoutImage(id)
    override fun sendHomeLayoutText(id: Int, font: String, x: Int, y: Int, width: Int, height: Int, text: String) =
        sendHomeLayoutTextPlatform(cm, id, font, x, y, width, height, text)
    override fun removeHomeLayoutText(id: Int) = cm.removeHomeLayoutText(id)
    override fun startHomeLayoutAnimation(x: Int, y: Int, width: Int, height: Int, intervalMs: Int) =
        cm.startHomeLayoutAnimation(x, y, width, height, intervalMs)
    override suspend fun sendHomeLayoutAnimationFrame(
        width: Int,
        height: Int,
        grayscale: ByteArray,
        intervalMs: Int,
        maxBusyRetries: Int?,
    ): String = cm.sendHomeLayoutAnimationFrame(
        width,
        height,
        grayscale,
        intervalMs,
        maxBusyRetries ?: CommandManager.DEFAULT_HOME_LAYOUT_BUSY_RETRIES,
    ).name
    override fun stopHomeLayoutAnimation() = cm.stopHomeLayoutAnimation()

    override fun sendAdjust(status: CommandManager.AdjustStatus, imageType: CommandManager.AdjustImageType) =
        cm.sendAdjust(status, imageType)
    override fun sendWakeupTiltThreshold(degrees: Int) = cm.sendWakeupTiltThreshold(degrees)

    override fun startImuData() = cm.startImuData()
    override fun stopImuData() = cm.stopImuData()
    override fun openGlassMic() = cm.openGlassMic()
    override fun closeGlassMic() = cm.closeGlassMic()
    override fun startMicStreaming() = cm.startMicStreaming()
    override fun stopMicStreaming() = cm.stopMicStreaming()
    override fun requestSystemStatus() = cm.requestSystemStatus()

    /**
     * 同期要求を送り、0x83 の返事を集める。グラスは設定を 1 項目ずつ 0x83 で送り、最後に SYNC_END を送ってから
     * 0x80 汎用応答（対象 0x83・成功）を返す。グラスの送信が詰まると途中で送るのをやめ、0x80（対象 0x83・失敗）を返す。
     * そのときは少し待って読み直す（最大 [SYNC_ATTEMPTS] 回）。
     * 何回かに分けて届いた値は合わせる。表示の高さ・距離（[GlassSettings.REQUIRED_KEYS]）がそろわなければ読めなかった扱い。
     * 読めなかったときは、同じグラス（deviceIdentifier）で最後に読めた値を返す。それも無ければ null
     */
    override suspend fun readSettings(): JsonObject? {
        val c = client ?: return null
        val id = c.deviceIdentifier
        return syncLock.withLock {
            // 別のグラスで読んだ値は捨てる
            if (lastRead?.first != id) lastRead = null
            val merged = readSettingsWithRetry(c)
            if (merged != null) {
                lastRead = id to merged
                merged
            } else {
                lastRead?.second
            }
        }
    }

    private suspend fun readSettingsWithRetry(c: GlassClient): JsonObject? {
        var merged: Map<String, JsonElement> = emptyMap()
        for (attempt in 0 until SYNC_ATTEMPTS) {
            if (attempt > 0) delay(RETRY_DELAYS_MS[minOf(attempt - 1, RETRY_DELAYS_MS.lastIndex)])
            if (!c.isConnectionValid) continue
            val (values, complete) = syncOnce(c)
            merged = merged + values
            if (complete && GlassSettings.hasRequired(merged)) break
        }
        if (!GlassSettings.hasRequired(merged)) return null
        return JsonObject(merged - GlassSettings.SYNC_END_KEY)
    }

    /**
     * 1 回分。(届いた値, 最後まで届いたか)。終わりは 0x80（対象 0x83）で見る。前の回の 0x80 が遅れて届くことがあるので、
     * この回の 0x83 が 1 つ届くまでの 0x80 は数えない。
     * SYNC_END が届いて 0x80 が来ないときは、少し待ってから最後まで届いた扱いにする
     */
    private suspend fun syncOnce(c: GlassClient): Pair<Map<String, JsonElement>, Boolean> {
        val values = MutableStateFlow<Map<String, JsonElement>>(emptyMap())
        val ack = CompletableDeferred<Boolean>()
        val endOrAck = CompletableDeferred<Unit>()
        var endSeen = false
        val cb = object : GlassNormalNotifyCallback {
            override fun onNormalNotify(bytes: ByteArray) {
                GlassSettings.parseAck(bytes)?.let { (cmd, ok) ->
                    if (cmd == 0x83 && values.value.isNotEmpty()) {
                        ack.complete(ok)
                        endOrAck.complete(Unit)
                    }
                    return
                }
                val (k, v) = GlassSettings.parseNotify(bytes) ?: return
                values.update { it + (k to v) }
                if (k == GlassSettings.SYNC_END_KEY) {
                    endSeen = true
                    endOrAck.complete(Unit)
                }
            }
        }
        c.addNormalNotifyCallback(cb)
        val complete = try {
            cm.requestSettingSync()
            withTimeoutOrNull(SYNC_TIMEOUT_MS) { endOrAck.await() }
            val ok = withTimeoutOrNull(ACK_WAIT_MS) { ack.await() }
            ok ?: endSeen
        } finally {
            c.removeNormalNotifyCallback(cb)
        }
        return values.value to complete
    }

    companion object {
        private const val SYNC_ATTEMPTS = 4
        private const val SYNC_TIMEOUT_MS = 3_000L
        private const val ACK_WAIT_MS = 500L
        private val RETRY_DELAYS_MS = longArrayOf(300, 800, 1_500)

        /** 設定の同期は 1 つずつ（返事に区別が無いので、重ねると混ざる） */
        private val syncLock = Mutex()

        /** 最後に読めた設定（deviceIdentifier → 設定）。別のグラスを読んだら捨てる */
        private var lastRead: Pair<String, JsonObject>? = null
    }

    override suspend fun captureScreenshot(): ByteArray? {
        val c = client ?: throw ScreenCaptureException("グラスのクライアントが無い")
        return try {
            c.captureScreenshot()
        } catch (e: GlassScreenshotTimeoutException) {
            throw ScreenCaptureException(
                "8 秒以内に画面のデータが届かなかった（出荷ファームウェアでは画面の取得が無効で、このエラーになる）",
            )
        } catch (e: IllegalStateException) {
            throw ScreenCaptureException(
                "画面を取れない状態: ${e.message ?: "IllegalStateException"}" +
                    "（未接続・ログの購読なし・取得中にもう一度、のどれか。ログの購読はアプリが SabaseOptions.screenCapture を有効にして接続し直す）",
            )
        }
    }
}

/**
 * ホーム画面の配置で使う `PacketCommandUtils` の型は、OS ごとに実装する。
 * Android ではクラスを名前で引いて同じ公開メソッドを呼ぶ。
 */
internal expect fun sendHomeLayoutPlatform(cm: CommandManager, placements: List<HomeLayoutPlacement>)

internal expect fun sendHomeLayoutTextPlatform(
    cm: CommandManager,
    id: Int,
    font: String,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    text: String,
)

/** `homeLayout` イベント。中身はプラグイン向けの JSON にして返す */
internal expect fun homeLayoutEvents(cm: CommandManager): Flow<GlassEvent>
