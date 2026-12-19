package glass.sabase.bridge

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64

/** プラグインから届いた引数が足りない・型が違うときの例外。メッセージは result の error に入る */
class BridgeArgumentException(message: String) : IllegalArgumentException(message)

/** 列挙型を名前で探す（例: "QUAD" → LayoutMode.QUAD） */
inline fun <reified E : Enum<E>> enumByName(name: String, label: String): E =
    enumValues<E>().firstOrNull { it.name == name }
        ?: throw BridgeArgumentException(
            "$label: '$name' は使えない（使える値: ${enumValues<E>().joinToString { it.name }}）",
        )

internal class Args(private val obj: JsonObject) {
    private fun prim(key: String): JsonPrimitive? {
        val v = obj[key] ?: return null
        if (v is JsonNull) return null
        return v as? JsonPrimitive ?: throw BridgeArgumentException("$key: 値の型が違う")
    }

    fun string(key: String): String = stringOrNull(key) ?: throw BridgeArgumentException("$key が必要")
    fun stringOrNull(key: String): String? = prim(key)?.content

    fun doubleOrNull(key: String): Double? =
        prim(key)?.let { it.doubleOrNull ?: throw BridgeArgumentException("$key: 数値が必要") }
    fun double(key: String): Double = doubleOrNull(key) ?: throw BridgeArgumentException("$key が必要")
    fun intOrNull(key: String): Int? = doubleOrNull(key)?.toInt()
    fun int(key: String): Int = double(key).toInt()
    fun long(key: String): Long = double(key).toLong()

    fun bool(key: String, default: Boolean = false): Boolean =
        prim(key)?.let { it.booleanOrNull ?: throw BridgeArgumentException("$key: true/false が必要") } ?: default

    inline fun <reified E : Enum<E>> enum(key: String): E = enumByName(string(key), key)
    inline fun <reified E : Enum<E>> enumOrNull(key: String): E? = stringOrNull(key)?.let { enumByName<E>(it, key) }

    fun objOrNull(key: String): Args? {
        val v = obj[key] ?: return null
        if (v is JsonNull) return null
        return Args(v as? JsonObject ?: throw BridgeArgumentException("$key: オブジェクトが必要"))
    }

    fun array(key: String): List<Args> {
        val v = obj[key] ?: throw BridgeArgumentException("$key が必要")
        val arr = v as? JsonArray ?: throw BridgeArgumentException("$key: 配列が必要")
        return arr.map { Args(it as? JsonObject ?: throw BridgeArgumentException("$key: 要素はオブジェクト")) }
    }

    /** { "0": "左上", "1": "右上" } → Map<Int, String> */
    fun intKeyedTexts(key: String): Map<Int, String> {
        val v = obj[key] ?: return emptyMap()
        if (v is JsonNull) return emptyMap()
        val o = v as? JsonObject ?: throw BridgeArgumentException("$key: オブジェクトが必要")
        return o.entries.associate { (k, value) ->
            val index = k.toIntOrNull() ?: throw BridgeArgumentException("$key: 領域の番号 '$k' が数字でない")
            index to value.jsonPrimitive.content
        }
    }

    /** { width, height, grayscale: base64 } を読む */
    fun image(): GrayImage {
        val width = int("width")
        val height = int("height")
        if (width <= 0 || height <= 0) throw BridgeArgumentException("width / height は 1 以上")
        val bytes = try {
            Base64.decode(string("grayscale"))
        } catch (e: IllegalArgumentException) {
            if (e is BridgeArgumentException) throw e
            throw BridgeArgumentException("grayscale: base64 として読めない")
        }
        val size = width * height
        if (bytes.size < size) {
            throw BridgeArgumentException("grayscale の長さ ${bytes.size} が width*height ($size) に足りない")
        }
        return GrayImage(width, height, if (bytes.size == size) bytes else bytes.copyOf(size))
    }
}

internal class GrayImage(val width: Int, val height: Int, val grayscale: ByteArray)

internal fun JsonObject?.asArgs() = Args(this ?: JsonObject(emptyMap()))
