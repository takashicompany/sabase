package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import kotlinx.coroutines.flow.MutableSharedFlow

/** 呼ばれた命令を記録するだけの GlassCommands（テスト用） */
class RecordingCommands : GlassCommands {
    data class Call(val method: String, val args: List<Any?>)

    val calls = mutableListOf<Call>()
    val eventFlow = MutableSharedFlow<GlassEvent>(extraBufferCapacity = 16)
    override val events = eventFlow
    var transferResult = true
    var frameResult = "SENT"
    var settings: kotlinx.serialization.json.JsonObject? = null

    override suspend fun readSettings(): kotlinx.serialization.json.JsonObject? = settings

    private fun record(method: String, vararg args: Any?) {
        calls += Call(method, args.toList())
    }

    override fun enterHomePage() {
        record("enterHomePage")
    }

    override fun enterEmptyScreenPage() {
        record("enterEmptyScreenPage")
    }

    override fun enterImageDisplayPage() {
        record("enterImageDisplayPage")
    }

    override fun enterTeleprompterPage() {
        record("enterTeleprompterPage")
    }

    override fun enterTranslatePage() {
        record("enterTranslatePage")
    }

    override fun enterAiChatPage() {
        record("enterAiChatPage")
    }

    override fun enterNavigationPage() {
        record("enterNavigationPage")
    }

    override fun enterGlassAngleAdjustmentPage() {
        record("enterGlassAngleAdjustmentPage")
    }

    override fun enterImuDebugPage() {
        record("enterImuDebugPage")
    }

    override fun sendEmptyScreenContent(content: String) {
        record("sendEmptyScreenContent", content)
    }

    override fun sendImage(width: Int, height: Int, grayscale: ByteArray) {
        record("sendImage", width, height, grayscale)
    }

    override fun sendLayout(mode: CommandManager.LayoutMode, texts: Map<Int, String>) {
        record("sendLayout", mode, texts)
    }

    override fun sendLayoutTexts(texts: Map<Int, String>) {
        record("sendLayoutTexts", texts)
    }

    override fun closeLayout() {
        record("closeLayout")
    }

    override fun sendCanvas(elements: List<CommandManager.CanvasElement>) {
        record("sendCanvas", elements)
    }

    override fun sendCanvasElements(elements: List<CommandManager.CanvasElement>) {
        record("sendCanvasElements", elements)
    }

    override fun sendCanvasImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray) {
        record("sendCanvasImage", id, x, y, width, height, grayscale)
    }

    override fun removeCanvasImage(id: Int) {
        record("removeCanvasImage", id)
    }

    override fun clearCanvas() {
        record("clearCanvas")
    }

    override fun closeCanvas() {
        record("closeCanvas")
    }

    override fun startCanvasAnimation(x: Int, y: Int, width: Int, height: Int, intervalMs: Int) {
        record("startCanvasAnimation", x, y, width, height, intervalMs)
    }

    override fun sendCanvasAnimationFrame(width: Int, height: Int, grayscale: ByteArray) {
        record("sendCanvasAnimationFrame", width, height, grayscale)
    }

    override fun stopCanvasAnimation() {
        record("stopCanvasAnimation")
    }

    override fun sendTeleprompterContent(content: String, percent: Int?) {
        record("sendTeleprompterContent", content, percent)
    }

    override fun sendTeleprompterLine(text: String, percent: Int, scrollUp: Boolean) {
        record("sendTeleprompterLine", text, percent, scrollUp)
    }

    override fun sendTeleprompterStatus(status: CommandManager.TeleprompterStatus, mode: CommandManager.TeleprompterMode) {
        record("sendTeleprompterStatus", status, mode)
    }

    override fun sendTeleprompterTime(time: String) {
        record("sendTeleprompterTime", time)
    }

    override fun clearInscriptionText() {
        record("clearInscriptionText")
    }

    override fun sendTranslateLanguage(source: String, target: String) {
        record("sendTranslateLanguage", source, target)
    }

    override fun sendTranslateContent(content: String) {
        record("sendTranslateContent", content)
    }

    override fun sendAiChatLanguage(languageCode: String) {
        record("sendAiChatLanguage", languageCode)
    }

    override fun sendAiChatSenderText(sender: CommandManager.AiChatSender, text: String, model: CommandManager.AiChatModel?) {
        record("sendAiChatSenderText", sender, text, model)
    }

    override fun sendAiChatSenderStatus(sender: CommandManager.AiChatSender, status: CommandManager.AiChatStatus, model: CommandManager.AiChatModel?, ) {
        record("sendAiChatSenderStatus", sender, status, model)
    }

    override fun sendAiChatText(text: String) {
        record("sendAiChatText", text)
    }

    override fun sendAiChatStatus(status: CommandManager.AiChatStatus) {
        record("sendAiChatStatus", status)
    }

    override fun clearAiChat() {
        record("clearAiChat")
    }

    override fun sendNaviLanguage(languageCode: String) {
        record("sendNaviLanguage", languageCode)
    }

    override fun sendNaviStatus(status: CommandManager.NaviStatus) {
        record("sendNaviStatus", status)
    }

    override fun sendNavi(maneuverIcon: CommandManager.ManeuverIcon, instructionText: String, distanceText: String, estimatedArrivalText: String, timeAndDistanceText: String, bitmapWidth: Int?, bitmapHeight: Int?, grayscale: ByteArray?, ) {
        record("sendNavi", maneuverIcon, instructionText, distanceText, estimatedArrivalText, timeAndDistanceText, bitmapWidth, bitmapHeight, grayscale)
    }

    override fun sendNaviLargeImage(width: Int, height: Int, grayscale: ByteArray) {
        record("sendNaviLargeImage", width, height, grayscale)
    }

    override fun sendNaviCourse(courseDegrees: Double) {
        record("sendNaviCourse", courseDegrees)
    }

    override fun sendMessage(name: String, title: String, time: Long, text: String) {
        record("sendMessage", name, title, time, text)
    }

    override fun syncNotificationCount(count: Int) {
        record("syncNotificationCount", count)
    }

    override fun syncTime() {
        record("syncTime")
    }

    override fun syncWeather(type: CommandManager.WeatherType, value: Int) {
        record("syncWeather", type, value)
    }

    override fun requestHomeLayout() {
        record("requestHomeLayout")
    }

    override fun sendHomeLayout(placements: List<HomeLayoutPlacement>) {
        record("sendHomeLayout", placements)
    }

    override fun resetHomeLayout() {
        record("resetHomeLayout")
    }

    override fun clearHomeLayoutContent() {
        record("clearHomeLayoutContent")
    }

    override fun sendHomeLayoutImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray) {
        record("sendHomeLayoutImage", id, x, y, width, height, grayscale)
    }

    override suspend fun transferHomeLayoutImage(id: Int, x: Int, y: Int, width: Int, height: Int, grayscale: ByteArray): Boolean {
        record("transferHomeLayoutImage", id, x, y, width, height, grayscale)
        return transferResult
    }

    override fun removeHomeLayoutImage(id: Int) {
        record("removeHomeLayoutImage", id)
    }

    override fun sendHomeLayoutText(id: Int, font: String, x: Int, y: Int, width: Int, height: Int, text: String) {
        record("sendHomeLayoutText", id, font, x, y, width, height, text)
    }

    override fun removeHomeLayoutText(id: Int) {
        record("removeHomeLayoutText", id)
    }

    override fun startHomeLayoutAnimation(x: Int, y: Int, width: Int, height: Int, intervalMs: Int) {
        record("startHomeLayoutAnimation", x, y, width, height, intervalMs)
    }

    override suspend fun sendHomeLayoutAnimationFrame(width: Int, height: Int, grayscale: ByteArray, intervalMs: Int, maxBusyRetries: Int?, ): String {
        record("sendHomeLayoutAnimationFrame", width, height, grayscale, intervalMs, maxBusyRetries)
        return frameResult
    }

    override fun stopHomeLayoutAnimation() {
        record("stopHomeLayoutAnimation")
    }

    override fun sendAdjust(status: CommandManager.AdjustStatus, imageType: CommandManager.AdjustImageType) {
        record("sendAdjust", status, imageType)
    }

    override fun sendWakeupTiltThreshold(degrees: Int) {
        record("sendWakeupTiltThreshold", degrees)
    }

    override fun startImuData() {
        record("startImuData")
    }

    override fun stopImuData() {
        record("stopImuData")
    }

    override fun openGlassMic() {
        record("openGlassMic")
    }

    override fun closeGlassMic() {
        record("closeGlassMic")
    }

    override fun startMicStreaming() {
        record("startMicStreaming")
    }

    override fun stopMicStreaming() {
        record("stopMicStreaming")
    }

    override fun requestSystemStatus() {
        record("requestSystemStatus")
    }

    var screenshot: () -> ByteArray? = { null }

    override suspend fun captureScreenshot(): ByteArray? {
        record("captureScreenshot")
        return screenshot()
    }
}
