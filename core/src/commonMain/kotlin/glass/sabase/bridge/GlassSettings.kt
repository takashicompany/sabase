package glass.sabase.bridge

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * グラスの設定（requestSettingSync の返事）と、そこから決まる「キャンバスの見える範囲」。
 *
 * キャンバス（576×360）の左上は、画面（640×480）の
 *   x = 32 + DISPLAY_DISTANCE_LEVEL（1 段で 1px）
 *   y = 60 + DISPLAY_HEIGHT_LEVEL（1 段で 1px）
 * に置かれ、画面からはみ出した分は見えない。公式ドキュメントにこの式は無い（グラスの個体や設定で変わることがある）。
 */
object GlassSettings {
    const val DISPLAY_WIDTH = 640
    const val DISPLAY_HEIGHT = 480
    const val CANVAS_WIDTH = 576
    const val CANVAS_HEIGHT = 360
    const val HEIGHT_KEY = "DISPLAY_HEIGHT_LEVEL"
    const val DISTANCE_KEY = "DISPLAY_DISTANCE_LEVEL"
    const val SYNC_END_KEY = "SYNC_END"

    /** 見える範囲の計算に要る項目。これがそろわなければ「読めた」としない */
    val REQUIRED_KEYS = listOf(HEIGHT_KEY, DISTANCE_KEY)
    private const val ORIGIN_X_BASE = 32
    private const val ORIGIN_Y_BASE = 60

    /**
     * 0x83 設定同期応答のパケット 1 つ（`01 83 80 LE(長さ)` + キー TLV 01 + 値 TLV）を (キー, 値) にする。
     * 値: 02 整数（2 / 4 バイト LE、符号付き）→ 数、03 真偽 → true/false、04 文字列、05 バイト列 → 16 進の文字列。
     * 0x83 でなければ null
     */
    fun parseNotify(b: ByteArray): Pair<String, JsonElement>? {
        if (b.size < 5 || b[1] != 0x83.toByte()) return null
        var i = 5
        var key: String? = null
        fun u16(p: Int) = (b[p].toInt() and 0xff) or ((b[p + 1].toInt() and 0xff) shl 8)
        while (i + 3 <= b.size) {
            val type = b[i].toInt() and 0xff
            val len = u16(i + 1)
            val s = i + 3
            if (s + len > b.size) return null
            val v = b.copyOfRange(s, s + len)
            if (type == 0x01) {
                key = v.decodeToString()
            } else if (key != null) {
                val value: JsonElement = when (type) {
                    0x02 -> when (len) {
                        2 -> JsonPrimitive(((v[0].toInt() and 0xff) or (v[1].toInt() shl 8)).toShort().toInt())
                        4 -> JsonPrimitive(
                            (v[0].toInt() and 0xff) or ((v[1].toInt() and 0xff) shl 8) or
                                ((v[2].toInt() and 0xff) shl 16) or (v[3].toInt() shl 24),
                        )
                        else -> JsonPrimitive(hex(v))
                    }
                    0x03 -> JsonPrimitive(v.isNotEmpty() && v[0].toInt() != 0)
                    0x04 -> JsonPrimitive(v.decodeToString())
                    else -> JsonPrimitive(hex(v))
                }
                return key to value
            }
            i = s + len
        }
        return null
    }

    /** 必要な項目（高さ・距離）が数でそろっているか */
    fun hasRequired(settings: Map<String, JsonElement>): Boolean =
        REQUIRED_KEYS.all { (settings[it] as? JsonPrimitive)?.intOrNull != null }

    /**
     * 0x80 汎用応答（`01 80 80 LE(長さ)` + 01: 対象コマンド ID 1 バイト + 02: 失敗 00 / 成功 01）を (対象, 成功か) にする。
     * 0x80 でなければ null
     */
    fun parseAck(b: ByteArray): Pair<Int, Boolean>? {
        if (b.size < 5 || b[1] != 0x80.toByte()) return null
        var i = 5
        var cmd: Int? = null
        var ok: Boolean? = null
        while (i + 3 <= b.size) {
            val type = b[i].toInt() and 0xff
            val len = (b[i + 1].toInt() and 0xff) or ((b[i + 2].toInt() and 0xff) shl 8)
            val s = i + 3
            if (len < 1 || s + len > b.size) return null
            when (type) {
                0x01 -> cmd = b[s].toInt() and 0xff
                0x02 -> ok = b[s].toInt() != 0
            }
            i = s + len
        }
        return if (cmd != null && ok != null) cmd to ok else null
    }

    private fun hex(v: ByteArray) = v.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    /** 設定からキャンバスの見える範囲を出す。設定が無い・値が無いときは 576×360 全体（source = "default"） */
    fun visibleCanvas(settings: JsonObject?): VisibleCanvas {
        val h = (settings?.get(HEIGHT_KEY) as? JsonPrimitive)?.intOrNull
        val d = (settings?.get(DISTANCE_KEY) as? JsonPrimitive)?.intOrNull
        if (h == null || d == null) return VisibleCanvas(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT, "default", h, d)
        return visibleCanvas(h, d)
    }

    fun visibleCanvas(heightLevel: Int, distanceLevel: Int): VisibleCanvas {
        val ox = ORIGIN_X_BASE + distanceLevel
        val oy = ORIGIN_Y_BASE + heightLevel
        val x0 = maxOf(0, -ox)
        val y0 = maxOf(0, -oy)
        val x1 = minOf(CANVAS_WIDTH, DISPLAY_WIDTH - ox)
        val y1 = minOf(CANVAS_HEIGHT, DISPLAY_HEIGHT - oy)
        return VisibleCanvas(x0, y0, maxOf(0, x1 - x0), maxOf(0, y1 - y0), "settings", heightLevel, distanceLevel, ox, oy)
    }
}

/**
 * キャンバスの見える範囲（キャンバスの座標）。source は "settings"（グラスの設定から計算）か "default"（読めなかったので全体）。
 * originX / originY はキャンバスの左上が画面（640×480）のどこに置かれるか（設定から計算したときだけ）
 */
data class VisibleCanvas(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val source: String,
    val heightLevel: Int? = null,
    val distanceLevel: Int? = null,
    val originX: Int? = null,
    val originY: Int? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("x", x)
        put("y", y)
        put("width", width)
        put("height", height)
        put("source", source)
        put("displayHeightLevel", heightLevel)
        put("displayDistanceLevel", distanceLevel)
        put("originX", originX)
        put("originY", originY)
    }

    companion object {
        val FULL = VisibleCanvas(0, 0, GlassSettings.CANVAS_WIDTH, GlassSettings.CANVAS_HEIGHT, "default")
    }
}
