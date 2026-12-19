package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeTest {
    /** sabera.js の call('...') の一覧（simulator/sdk/sabera.js から） */
    private val jsMethods = setOf("clearAiChat", "clearCanvas", "clearHomeLayoutContent", "clearInscriptionText", "closeCanvas", "closeGlassMic", "closeLayout", "enterAiChatPage", "enterEmptyScreenPage", "enterGlassAngleAdjustmentPage", "enterHomePage", "enterImageDisplayPage", "enterImuDebugPage", "enterNavigationPage", "enterTeleprompterPage", "enterTranslatePage", "openGlassMic", "removeCanvasImage", "removeHomeLayoutImage", "removeHomeLayoutText", "requestHomeLayout", "requestSystemStatus", "resetHomeLayout", "sendAdjust", "sendAiChatLanguage", "sendAiChatSenderStatus", "sendAiChatSenderText", "sendAiChatStatus", "sendAiChatText", "sendCanvas", "sendCanvasAnimationFrame", "sendCanvasElements", "sendCanvasImage", "sendEmptyScreenContent", "sendHomeLayout", "sendHomeLayoutAnimationFrame", "sendHomeLayoutImage", "sendHomeLayoutText", "sendImage", "sendLayout", "sendLayoutTexts", "sendMessage", "sendNavi", "sendNaviCourse", "sendNaviLanguage", "sendNaviLargeImage", "sendNaviStatus", "sendTeleprompterContent", "sendTeleprompterLine", "sendTeleprompterStatus", "sendTeleprompterTime", "sendTranslateContent", "sendTranslateLanguage", "sendWakeupTiltThreshold", "startCanvasAnimation", "startHomeLayoutAnimation", "startImuData", "startMicStreaming", "stopCanvasAnimation", "stopHomeLayoutAnimation", "stopImuData", "stopMicStreaming", "syncNotificationCount", "syncTime", "syncWeather", "transferHomeLayoutImage", "captureScreenshot", "readSettings", "getVisibleCanvas")

    private class Harness(scope: TestScope) {
        val sent = mutableListOf<JsonObject>()
        val commands = RecordingCommands()
        val bridge = Bridge(scope.backgroundScope, "test") { sent += Json.parseToJsonElement(it).jsonObject }

        fun call(id: Int, method: String, args: String = "{}") =
            bridge.onMessage("""{"sabera":1,"kind":"call","id":$id,"method":"$method","args":$args}""")

        fun result(id: Int): JsonObject = sent.last {
            it["kind"]?.jsonPrimitive?.content == "result" && it["id"]?.jsonPrimitive?.int == id
        }

        fun events(name: String) = sent.filter {
            it["kind"]?.jsonPrimitive?.content == "event" && it["event"]?.jsonPrimitive?.content == name
        }
    }

    private fun JsonObject.ok() = this["ok"]!!.jsonPrimitive.boolean

    @Test
    fun coversEveryMethodOfSaberaJs() {
        assertEquals(jsMethods, Bridge.methods)
    }

    @Test
    fun visibleCanvasComesFromTheGlassSettings() = runTest {
        val h = Harness(this)
        // 未接続: 576×360 全体（source: default）
        h.call(1, "getVisibleCanvas")
        runCurrent()
        assertEquals("default", h.result(1)["value"]!!.jsonObject["source"]!!.jsonPrimitive.content)
        assertEquals(360, h.result(1)["value"]!!.jsonObject["height"]!!.jsonPrimitive.int)
        // つなぐと設定を読んで、見える範囲をイベントで知らせる
        h.commands.settings = buildJsonObject { put("DISPLAY_HEIGHT_LEVEL", 90); put("DISPLAY_DISTANCE_LEVEL", 27) }
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        runCurrent()
        val ev = h.events("visibleCanvas").single()["data"]!!.jsonObject
        assertEquals(330, ev["height"]!!.jsonPrimitive.int)
        assertEquals("settings", ev["source"]!!.jsonPrimitive.content)
        h.call(2, "getVisibleCanvas")
        runCurrent()
        assertEquals(330, h.result(2)["value"]!!.jsonObject["height"]!!.jsonPrimitive.int)
        h.call(3, "readSettings")
        runCurrent()
        assertEquals(90, h.result(3)["value"]!!.jsonObject["DISPLAY_HEIGHT_LEVEL"]!!.jsonPrimitive.int)
    }

    @Test
    fun visibleCanvasIsNotRememberedWhenTheSettingsCouldNotBeRead() = runTest {
        val h = Harness(this)
        h.commands.settings = null
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        runCurrent()
        assertEquals("default", h.events("visibleCanvas").single()["data"]!!.jsonObject["source"]!!.jsonPrimitive.content)
        // 次に聞かれたときに読み直す
        h.commands.settings = buildJsonObject { put("DISPLAY_HEIGHT_LEVEL", 60); put("DISPLAY_DISTANCE_LEVEL", 27) }
        h.call(1, "getVisibleCanvas")
        runCurrent()
        assertEquals("settings", h.result(1)["value"]!!.jsonObject["source"]!!.jsonPrimitive.content)
        assertEquals(360, h.result(1)["value"]!!.jsonObject["height"]!!.jsonPrimitive.int)
    }

    @Test
    fun helloReturnsState() = runTest {
        val h = Harness(this)
        h.bridge.onMessage("""{"sabera":1,"kind":"hello"}""")
        val state = h.events("state").single()["data"]!!.jsonObject
        assertEquals(false, state["connected"]!!.jsonPrimitive.boolean)
        assertEquals(false, state["paused"]!!.jsonPrimitive.boolean)
        assertEquals("test", state["host"]!!.jsonPrimitive.content)
    }

    @Test
    fun ignoresOtherProtocolsAndBrokenJson() = runTest {
        val h = Harness(this)
        h.bridge.onMessage("""{"sabera":2,"kind":"hello"}""")
        h.bridge.onMessage("not json")
        assertTrue(h.sent.isEmpty())
    }

    @Test
    fun callsAreDispatchedWhenConnected() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        h.call(1, "enterEmptyScreenPage")
        h.call(2, "sendEmptyScreenContent", """{"content":"こんにちは"}""")
        h.call(3, "sendLayout", """{"mode":"QUAD","texts":{"0":"左上","3":"右下"}}""")
        h.call(4, "sendCanvas", """{"elements":[{"id":0,"x":16,"y":8,"width":240,"height":40,"text":"上"}]}""")
        h.call(5, "sendTeleprompterStatus", """{"status":"STARTED","mode":"TELEPROMPT"}""")
        h.call(6, "sendTeleprompterContent", """{"content":"原稿"}""")
        h.call(7, "sendAiChatSenderText", """{"sender":"AI","text":"晴れ","model":"SABERA_AI"}""")
        h.call(8, "sendNaviCourse", """{"courseDegrees":90.5}""")
        h.call(9, "sendMessage", """{"name":"チャット","title":"Aさん","time":1700000000,"text":"今どこ？"}""")
        h.call(10, "syncWeather", """{"type":"TEMPERATURE","value":18}""")
        h.call(11, "sendHomeLayout", """{"placements":[{"key":"TIME","x":10,"y":20,"visible":false}]}""")
        h.call(12, "sendAdjust", """{"status":"SHOW","imageType":"HOME"}""")
        h.call(13, "startImuData")
        for (id in 1..13) assertTrue(h.result(id).ok(), "id=$id")
        assertFalse(h.result(1).containsKey("value"))

        val calls = h.commands.calls
        assertEquals(13, calls.size)
        assertEquals(RecordingCommands.Call("sendEmptyScreenContent", listOf("こんにちは")), calls[1])
        assertEquals(listOf(CommandManager.LayoutMode.QUAD, mapOf(0 to "左上", 3 to "右下")), calls[2].args)
        assertEquals(listOf(listOf(CommandManager.CanvasElement(0, 16, 8, 240, 40, "上"))), calls[3].args)
        assertEquals(
            listOf(CommandManager.TeleprompterStatus.STARTED, CommandManager.TeleprompterMode.TELEPROMPT),
            calls[4].args,
        )
        assertEquals(listOf("原稿", null), calls[5].args)
        assertEquals(
            listOf(CommandManager.AiChatSender.AI, "晴れ", CommandManager.AiChatModel.SABERA_AI),
            calls[6].args,
        )
        assertEquals(listOf(90.5), calls[7].args)
        assertEquals(listOf("チャット", "Aさん", 1700000000L, "今どこ？"), calls[8].args)
        // 気温は摂氏で受け取り、グラスへは +273 して送る（Bluetooth コマンド仕様 0x0B）
        assertEquals(listOf(CommandManager.WeatherType.TEMPERATURE, 18 + 273), calls[9].args)
        assertEquals(listOf(listOf(HomeLayoutPlacement("TIME", 10, 20, false))), calls[10].args)
        assertEquals("startImuData", calls[12].method)
    }

    @Test
    fun imagesAreDecodedFromBase64() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        val pixels = ByteArray(6) { (it * 40).toByte() }
        val b64 = Base64.encode(pixels)
        h.call(1, "sendImage", """{"width":3,"height":2,"grayscale":"$b64"}""")
        h.call(2, "sendCanvasImage", """{"id":1,"x":16,"y":84,"width":3,"height":2,"grayscale":"$b64"}""")
        h.call(
            3,
            "sendNavi",
            """{"maneuverIcon":"TURN_LEFT","instructionText":"左","distanceText":"50m",""" +
                """"estimatedArrivalText":"12:00","timeAndDistanceText":"5分","map":{"width":3,"height":2,"grayscale":"$b64"}}""",
        )
        h.call(4, "sendImage", """{"width":4,"height":4,"grayscale":"$b64"}""")
        assertTrue(h.result(1).ok())
        assertTrue(h.result(2).ok())
        assertTrue(h.result(3).ok())
        assertFalse(h.result(4).ok(), "画素が足りない画像はエラー")

        val (send, canvas, navi) = h.commands.calls
        assertEquals(listOf<Any?>(3, 2), send.args.take(2))
        assertContentEquals(pixels, send.args[2] as ByteArray)
        assertEquals(listOf<Any?>(1, 16, 84, 3, 2), canvas.args.take(5))
        assertContentEquals(pixels, canvas.args[5] as ByteArray)
        assertEquals(CommandManager.ManeuverIcon.TURN_LEFT, navi.args[0])
        assertEquals(listOf<Any?>(3, 2), navi.args.subList(5, 7))
        assertContentEquals(pixels, navi.args[7] as ByteArray)
        assertEquals(3, h.commands.calls.size)
    }

    @Test
    fun awaitedCallsReplyWithTheirValue() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        val b64 = Base64.encode(ByteArray(4))
        h.commands.transferResult = true
        h.commands.frameResult = "BUSY"
        h.call(1, "transferHomeLayoutImage", """{"id":0,"x":16,"y":230,"width":2,"height":2,"grayscale":"$b64"}""")
        h.call(2, "sendHomeLayoutAnimationFrame", """{"width":2,"height":2,"grayscale":"$b64","intervalMs":60,"maxBusyRetries":20}""")
        h.call(3, "sendHomeLayoutAnimationFrame", """{"width":2,"height":2,"grayscale":"$b64"}""")
        runCurrent()
        assertEquals(true, h.result(1)["value"]!!.jsonPrimitive.boolean)
        assertEquals("BUSY", h.result(2)["value"]!!.jsonPrimitive.content)
        assertEquals(listOf<Any?>(2, 2), h.commands.calls[1].args.take(2))
        assertEquals(listOf<Any?>(60, 20), h.commands.calls[1].args.takeLast(2))
        assertEquals(listOf<Any?>(Bridge.DEFAULT_FRAME_RETRY_INTERVAL_MS, null), h.commands.calls[2].args.takeLast(2))
    }

    @Test
    fun captureScreenshotReturnsPixelsOrReason() = runTest {
        val sent = mutableListOf<JsonObject>()
        var shot: Pair<Int, ByteArray>? = null
        val bridge = Bridge(
            backgroundScope,
            "test",
            onScreenshot = { w, _, px, _ -> shot = w to px },
        ) { sent += Json.parseToJsonElement(it).jsonObject }
        fun result(id: Int) = sent.last { it["kind"]?.jsonPrimitive?.content == "result" && it["id"]?.jsonPrimitive?.int == id }
        fun call(id: Int) = bridge.onMessage("""{"sabera":1,"kind":"call","id":$id,"method":"captureScreenshot","args":{}}""")
        val cmds = RecordingCommands()

        // 未接続は理由つきのエラー
        call(1)
        assertFalse(result(1).ok())
        assertTrue(result(1)["error"]!!.jsonPrimitive.content.contains("未接続"), result(1).toString())

        bridge.setConnection(cmds, connected = true, paused = false)
        // 取れたら 640x480 の画素（base64）とアプリへの知らせ
        cmds.screenshot = { ByteArray(640 * 480) { 7 } }
        call(2)
        runCurrent()
        val v = result(2)["value"]!!.jsonObject
        assertEquals(640, v["width"]!!.jsonPrimitive.int)
        assertEquals(480, v["height"]!!.jsonPrimitive.int)
        assertEquals("green8", v["format"]!!.jsonPrimitive.content)
        assertEquals(640 * 480, Base64.decode(v["pixels"]!!.jsonPrimitive.content).size)
        assertEquals(640, shot!!.first)
        assertEquals(7, shot!!.second[0].toInt())

        // 表示が安定しない（null）・SDK の失敗は理由つきのエラー
        cmds.screenshot = { null }
        call(3)
        runCurrent()
        cmds.screenshot = { throw ScreenCaptureException("8 秒以内に届かなかった") }
        call(4)
        runCurrent()
        assertFalse(result(3).ok())
        assertTrue(result(3)["error"]!!.jsonPrimitive.content.contains("安定"), result(3).toString())
        assertEquals("8 秒以内に届かなかった", result(4)["error"]!!.jsonPrimitive.content)
    }

    @Test
    fun offlineCallsAreDroppedButAnswered() = runTest {
        val h = Harness(this)
        h.call(1, "enterHomePage")
        h.call(2, "transferHomeLayoutImage", """{"id":0,"x":0,"y":0,"width":1,"height":1,"grayscale":"AA=="}""")
        h.call(3, "sendHomeLayoutAnimationFrame", """{"width":1,"height":1,"grayscale":"AA=="}""")
        runCurrent()
        assertTrue(h.result(1).ok())
        assertEquals(false, h.result(2)["value"]!!.jsonPrimitive.boolean)
        assertEquals("BUSY", h.result(3)["value"]!!.jsonPrimitive.content)
        assertTrue(h.commands.calls.isEmpty())
    }

    @Test
    fun unknownMethodAndBadArgumentsFail() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        h.call(1, "doSomethingElse")
        h.call(2, "sendLayout", """{"mode":"HEXA"}""")
        h.call(3, "sendEmptyScreenContent", "{}")
        assertFalse(h.result(1).ok())
        assertEquals("unknown method: doSomethingElse", h.result(1)["error"]!!.jsonPrimitive.content)
        assertFalse(h.result(2).ok())
        assertTrue(h.result(2)["error"]!!.jsonPrimitive.content.contains("QUAD"))
        assertFalse(h.result(3).ok())
        assertTrue(h.commands.calls.isEmpty())
    }

    @Test
    fun eventsAreSerialized() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        runCurrent()
        val connection = h.events("connection").single()["data"]!!.jsonObject
        assertTrue(connection["connected"]!!.jsonPrimitive.boolean)
        assertFalse(connection["paused"]!!.jsonPrimitive.boolean)

        h.commands.eventFlow.emit(GlassEvent("gesture", buildJsonObject { put("type", "DOUBLE_TAP") }))
        h.commands.eventFlow.emit(GlassEvent("battery", buildJsonObject { put("level", 55) }))
        h.commands.eventFlow.emit(GlassEvent("mic", buildJsonObject { put("pcm", Base64.encode(ByteArray(640))) }))
        runCurrent()
        assertEquals("DOUBLE_TAP", h.events("gesture").single()["data"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(55, h.events("battery").single()["data"]!!.jsonObject["level"]!!.jsonPrimitive.int)
        assertEquals(1, h.events("mic").size)
        h.events("gesture").single().let { assertEquals(1, it["sabera"]!!.jsonPrimitive.int) }

        // hello の state に最新の電池が入る
        h.bridge.onMessage("""{"sabera":1,"kind":"hello"}""")
        val state = h.events("state").single()["data"]!!.jsonObject
        assertEquals(55, state["batteryLevel"]!!.jsonPrimitive.int)
        assertTrue(state["connected"]!!.jsonPrimitive.boolean)

        // 一時停止中は入力を流さない
        h.bridge.setConnection(h.commands, connected = true, paused = true)
        h.commands.eventFlow.emit(GlassEvent("gesture", buildJsonObject { put("type", "HOLD") }))
        runCurrent()
        assertEquals(1, h.events("gesture").size)
        val paused = h.events("connection").last()["data"]!!.jsonObject
        assertTrue(paused["paused"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun pausedStateMeansTheSameInStateAndConnectionEvent() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = true)
        runCurrent()
        val ev = h.events("connection").last()["data"]!!.jsonObject
        h.bridge.onMessage("""{"sabera":1,"kind":"hello"}""")
        val st = h.events("state").single()["data"]!!.jsonObject
        // どちらも「命令は届かない・一時停止中」
        assertEquals(st["connected"]!!.jsonPrimitive.boolean, ev["connected"]!!.jsonPrimitive.boolean)
        assertFalse(ev["connected"]!!.jsonPrimitive.boolean)
        assertTrue(ev["paused"]!!.jsonPrimitive.boolean)
        assertTrue(st["paused"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun appCanFilterEventsBeforeThePlugin() = runTest {
        val sent = mutableListOf<JsonObject>()
        val cmds = RecordingCommands()
        val b = Bridge(backgroundScope, "test", intercept = { it.data["type"]?.jsonPrimitive?.content == "DOUBLE_TAP" }) {
            sent += Json.parseToJsonElement(it).jsonObject
        }
        b.setConnection(cmds, connected = true, paused = false)
        runCurrent()
        cmds.eventFlow.emit(GlassEvent("gesture", buildJsonObject { put("type", "DOUBLE_TAP") }))
        cmds.eventFlow.emit(GlassEvent("gesture", buildJsonObject { put("type", "SINGLE_TAP") }))
        runCurrent()
        val gestures = sent.filter { it["event"]?.jsonPrimitive?.content == "gesture" }
        assertEquals(listOf("SINGLE_TAP"), gestures.map { it["data"]!!.jsonObject["type"]!!.jsonPrimitive.content })
    }

    @Test
    fun restoreUndoesWhatThePluginChanged() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        h.call(1, "openGlassMic")
        h.call(2, "startMicStreaming")
        h.call(3, "startImuData")
        h.call(4, "sendCanvas", """{"elements":[]}""")
        h.call(5, "sendHomeLayout", """{"placements":[]}""")
        h.commands.calls.clear()
        val undone = h.bridge.restoreGlasses()
        assertEquals(listOf("stopImuData", "stopMicStreaming", "closeGlassMic", "closeCanvas", "enterHomePage"), undone)
        assertEquals(undone, h.commands.calls.map { it.method })
        // 2回目は何もしない（戻すものが無い）
        assertTrue(h.bridge.restoreGlasses().isEmpty())
    }

    @Test
    fun restoreDoesNothingWhenPluginChangedNothing() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        h.call(1, "syncTime")
        h.commands.calls.clear()
        assertTrue(h.bridge.restoreGlasses().isEmpty())
        assertTrue(h.commands.calls.isEmpty())
    }

    /** 通知の時刻は秒。ミリ秒は未接続でも失敗にしてグラスに渡さない */
    @Test
    fun sendMessageTimeIsInSeconds() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        h.call(1, "sendMessage", """{"name":"a","title":"b","time":1700000000000,"text":"c"}""")
        assertFalse(h.result(1).ok())
        assertTrue(h.result(1)["error"]!!.jsonPrimitive.content.contains("秒"))
        assertTrue(h.commands.calls.isEmpty())
        h.call(2, "sendMessage", """{"name":"a","title":"b","time":1700000000,"text":"c"}""")
        assertTrue(h.result(2).ok())
        assertEquals(1700000000L, h.commands.calls.single().args[2])
        h.bridge.setConnection(null, connected = false, paused = false)
        h.call(3, "sendMessage", """{"name":"a","title":"b","time":1700000000000,"text":"c"}""")
        assertFalse(h.result(3).ok())
    }

    /** 気温は摂氏で受け取り +273 して送る（Bluetooth コマンド仕様 0x0B）。アイコンはそのまま。範囲外は失敗 */
    @Test
    fun syncWeatherTemperatureIsCelsius() = runTest {
        val h = Harness(this)
        h.bridge.setConnection(h.commands, connected = true, paused = false)
        h.call(1, "syncWeather", """{"type":"TEMPERATURE","value":-5}""")
        h.call(2, "syncWeather", """{"type":"ICON","value":3}""")
        h.call(3, "syncWeather", """{"type":"TEMPERATURE","value":-300}""")
        assertTrue(h.result(1).ok())
        assertTrue(h.result(2).ok())
        assertFalse(h.result(3).ok())
        assertEquals(
            listOf(listOf(CommandManager.WeatherType.TEMPERATURE, 268), listOf(CommandManager.WeatherType.ICON, 3)),
            h.commands.calls.map { it.args },
        )
    }
}
