package glass.sabase.bridge

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GlassSettingsTest {
    private fun bytes(hex: String) = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun parsesSettingNotifies() {
        // グラスから届く形のデータ
        assertEquals(
            "DISPLAY_HEIGHT_LEVEL" to JsonPrimitive(90),
            GlassSettings.parseNotify(bytes("01 83 80 1C 00 01 14 00 44 49 53 50 4C 41 59 5F 48 45 49 47 48 54 5F 4C 45 56 45 4C 02 02 00 5A 00")),
        )
        assertEquals(
            "AR_NAME" to JsonPrimitive("SABERA_T01"),
            GlassSettings.parseNotify(bytes("01 83 80 17 00 01 07 00 41 52 5F 4E 41 4D 45 04 0A 00 53 41 42 45 52 41 5F 54 30 31")),
        )
        assertEquals(
            "WEAR_DETECTION" to JsonPrimitive(true),
            GlassSettings.parseNotify(bytes("01 83 80 16 00 01 0E 00 57 45 41 52 5F 44 45 54 45 43 54 49 4F 4E 03 02 00 01 00")),
        )
        assertNull(GlassSettings.parseNotify(bytes("01 82 80 01 00 00")))
    }

    @Test
    fun visibleCanvasFollowsTheFormula() {
        // 高さ 90・距離 27: 左上 (59,150)、下 30px が画面の外
        assertEquals(VisibleCanvas(0, 0, 576, 330, "settings", 90, 27, 59, 150), GlassSettings.visibleCanvas(90, 27))
        // 高さ 60: 全部見える
        assertEquals(VisibleCanvas(0, 0, 576, 360, "settings", 60, 27, 59, 120), GlassSettings.visibleCanvas(60, 27))
        // 距離が大きいと右が切れる
        assertEquals(560, GlassSettings.visibleCanvas(60, 48).width)
        // 設定が読めないときは全体
        assertEquals(VisibleCanvas.FULL, GlassSettings.visibleCanvas(null))
        val s = buildJsonObject { put("DISPLAY_HEIGHT_LEVEL", 90); put("DISPLAY_DISTANCE_LEVEL", 27) }
        assertEquals(330, GlassSettings.visibleCanvas(s).height)
    }

    @Test
    fun parsesAckForTheSettingSync() {
        // グラスから届く形のデータ: 同期の成功と、送信が詰まって途中でやめたとき
        assertEquals(0x83 to true, GlassSettings.parseAck(bytes("01 80 80 08 00 01 01 00 83 02 01 00 01")))
        assertEquals(0x83 to false, GlassSettings.parseAck(bytes("01 80 80 08 00 01 01 00 83 02 01 00 00")))
        assertNull(GlassSettings.parseAck(bytes("01 83 80 10 00 01 08 00 53 59 4E 43 5F 45 4E 44 03 02 00 01 00")))
    }

    @Test
    fun requiresHeightAndDistance() {
        assertEquals(true, GlassSettings.hasRequired(buildJsonObject { put("DISPLAY_HEIGHT_LEVEL", 60); put("DISPLAY_DISTANCE_LEVEL", 27) }))
        assertEquals(false, GlassSettings.hasRequired(buildJsonObject { put("DISPLAY_HEIGHT_LEVEL", 60) }))
    }
}
