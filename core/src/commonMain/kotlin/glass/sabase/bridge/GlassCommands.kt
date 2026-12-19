package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

/** ホーム画面の要素の位置（SDK の `PacketCommandUtils.HomeLayoutKey.Placement` に対応。key は `Element` の名前） */
data class HomeLayoutPlacement(val key: String, val x: Int, val y: Int, val visible: Boolean)

/** グラスから届くイベント。プラグインへそのまま `{ kind: "event", event, data }` で送る */
data class GlassEvent(val name: String, val data: JsonObject)

/**
 * Bridge が使うグラスの命令。SDK の `CommandManager` と同じ名前・同じ引数。
 * 本番は [SdkGlassCommands]、テストでは記録するだけの偽物を使う。
 */
interface GlassCommands {
    /** gesture / imu / mic / battery / charging / homeLayout を流す */
    val events: Flow<GlassEvent>

    fun enterHomePage()
    fun enterEmptyScreenPage()
    fun enterImageDisplayPage()
    fun enterTeleprompterPage()
    fun enterTranslatePage()
    fun enterAiChatPage()
    fun enterNavigationPage()
    fun enterGlassAngleAdjustmentPage()
    fun enterImuDebugPage()

    fun sendEmptyScreenContent(content: String)
    fun sendImage(width: Int, height: Int, grayscale: ByteArray)

    fun sendLayout(mode: CommandManager.LayoutMode, texts: Map<Int, String>)
    fun sendLayoutTexts(texts: Map<Int, String>)
    fun closeLayout()

    fun sendCanvas(elements: List<CommandManager.CanvasElement>)
    fun sendCanvasElements(elements: List<CommandManager.CanvasElement>)
    fun sendCanvasImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray)
    fun removeCanvasImage(id: Int)
    fun clearCanvas()
    fun closeCanvas()
    fun startCanvasAnimation(x: Int, y: Int, width: Int, height: Int, intervalMs: Int)
    fun sendCanvasAnimationFrame(width: Int, height: Int, grayscale: ByteArray)
    fun stopCanvasAnimation()

    fun sendTeleprompterContent(content: String, percent: Int?)
    fun sendTeleprompterLine(text: String, percent: Int, scrollUp: Boolean)
    fun sendTeleprompterStatus(status: CommandManager.TeleprompterStatus, mode: CommandManager.TeleprompterMode)
    fun sendTeleprompterTime(time: String)
    fun clearInscriptionText()

    fun sendTranslateLanguage(source: String, target: String)
    fun sendTranslateContent(content: String)

    fun sendAiChatLanguage(languageCode: String)
    fun sendAiChatSenderText(sender: CommandManager.AiChatSender, text: String, model: CommandManager.AiChatModel?)
    fun sendAiChatSenderStatus(
        sender: CommandManager.AiChatSender,
        status: CommandManager.AiChatStatus,
        model: CommandManager.AiChatModel?,
    )
    fun sendAiChatText(text: String)
    fun sendAiChatStatus(status: CommandManager.AiChatStatus)
    fun clearAiChat()

    fun sendNaviLanguage(languageCode: String)
    fun sendNaviStatus(status: CommandManager.NaviStatus)
    fun sendNavi(
        maneuverIcon: CommandManager.ManeuverIcon,
        instructionText: String,
        distanceText: String,
        estimatedArrivalText: String,
        timeAndDistanceText: String,
        bitmapWidth: Int?,
        bitmapHeight: Int?,
        grayscale: ByteArray?,
    )
    fun sendNaviLargeImage(width: Int, height: Int, grayscale: ByteArray)
    fun sendNaviCourse(courseDegrees: Double)

    fun sendMessage(name: String, title: String, time: Long, text: String)
    fun syncNotificationCount(count: Int)
    fun syncTime()
    fun syncWeather(type: CommandManager.WeatherType, value: Int)

    fun requestHomeLayout()
    fun sendHomeLayout(placements: List<HomeLayoutPlacement>)
    fun resetHomeLayout()
    fun clearHomeLayoutContent()
    fun sendHomeLayoutImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray)
    suspend fun transferHomeLayoutImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray): Boolean
    fun removeHomeLayoutImage(id: Int)
    /** font は `PacketCommandUtils.HomeLayoutKey.TextFont` の名前 */
    fun sendHomeLayoutText(id: Int, font: String, x: Int, y: Int, width: Int, height: Int, text: String)
    fun removeHomeLayoutText(id: Int)
    fun startHomeLayoutAnimation(x: Int, y: Int, width: Int, height: Int, intervalMs: Int)
    /** 戻り値は `CommandManager.HomeLayoutFrameResult` の名前 */
    suspend fun sendHomeLayoutAnimationFrame(
        width: Int,
        height: Int,
        grayscale: ByteArray,
        intervalMs: Int,
        maxBusyRetries: Int?,
    ): String
    fun stopHomeLayoutAnimation()

    fun sendAdjust(status: CommandManager.AdjustStatus, imageType: CommandManager.AdjustImageType)
    fun sendWakeupTiltThreshold(degrees: Int)

    fun startImuData()
    fun stopImuData()
    fun openGlassMic()
    fun closeGlassMic()
    fun startMicStreaming()
    fun stopMicStreaming()
    fun requestSystemStatus()

    /**
     * グラスの表示を 1 枚取る（SDK 1.3.1 の `GlassClient.captureScreenshot`）。640×480、左上から行の順、1 画素 1 バイト（0〜255、緑の明るさ 8 段階）。
     * 表示が安定しなければ null。開発ファームウェア（CONFIG_APP_SCREEN_CAPTURE=y）と、接続前の
     * `SabaseOptions.screenCapture = true`（ログの購読）が要る。取れないときは例外。
     * 既定は「この口では取れない」の例外（取れるのは SDK のつながりと、それを包んで中へ渡すものだけ）
     */
    suspend fun captureScreenshot(): ByteArray? =
        throw ScreenCaptureException("このグラスのつながりは画面の取得に対応していない")

    /**
     * グラスの設定の今の値を読む（SDK の `requestSettingSync`。返事は 0x83 設定同期応答）。読むだけで書き換えない。
     * キー → 値（数・真偽・文字列。バイト列は 16 進の文字列）。読めなければ null（既定。読めるのは SDK のつながりと、それを包むもの）
     */
    suspend fun readSettings(): JsonObject? = null
}

/** 画面の取得に失敗した（message は理由。プラグインへの error にそのまま入る） */
class ScreenCaptureException(message: String) : Exception(message)
