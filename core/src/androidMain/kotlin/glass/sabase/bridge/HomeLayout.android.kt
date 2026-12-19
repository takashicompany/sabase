package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// ホーム画面の配置の型（PacketCommandUtils.HomeLayoutKey.* など）は、Android ではクラスを名前で引いて扱う。
// CommandManager の公開メソッドはこの型を受け取る・返すので、ここで名前から作って呼ぶ（iOS 側は型で直接呼ぶ）。
private const val PKG = "app.jigglass.glass.PacketCommandUtils"

private fun cls(name: String): Class<*> = Class.forName("$PKG\$$name")

private fun enumConstant(className: String, name: String, label: String): Any {
    val values = cls(className).enumConstants ?: error("$className is not an enum")
    return values.firstOrNull { (it as Enum<*>).name == name }
        ?: throw IllegalArgumentException(
            "unknown $label: $name (one of ${values.joinToString { (it as Enum<*>).name }})",
        )
}

private fun Any.get(getter: String): Any? = javaClass.getMethod(getter).invoke(this)

private fun Any.int(getter: String): Int = get(getter) as Int

private fun Any.bool(getter: String): Boolean = get(getter) as Boolean

private fun Any.enumName(getter: String): String = (get(getter) as Enum<*>).name

internal actual fun sendHomeLayoutPlatform(cm: CommandManager, placements: List<HomeLayoutPlacement>) {
    val elementClass = cls("HomeLayoutKey\$Element")
    val ctor = cls("HomeLayoutKey\$Placement").getConstructor(
        elementClass,
        Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType,
        Boolean::class.javaPrimitiveType,
    )
    val list = placements.map { p ->
        ctor.newInstance(enumConstant("HomeLayoutKey\$Element", p.key, "key"), p.x, p.y, p.visible)
    }
    cm.javaClass.getMethod("sendHomeLayout", List::class.java).invoke(cm, list)
}

internal actual fun sendHomeLayoutTextPlatform(
    cm: CommandManager,
    id: Int,
    font: String,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    text: String,
) {
    val i = Int::class.javaPrimitiveType
    cm.javaClass
        .getMethod("sendHomeLayoutText", i, cls("HomeLayoutKey\$TextFont"), i, i, i, i, String::class.java)
        .invoke(cm, id, enumConstant("HomeLayoutKey\$TextFont", font, "font"), x, y, width, height, text)
}

internal actual fun homeLayoutEvents(cm: CommandManager): Flow<GlassEvent> {
    @Suppress("UNCHECKED_CAST")
    val flow = runCatching { cm.javaClass.getMethod("getHomeLayout").invoke(cm) as SharedFlow<Any> }
        .getOrNull() ?: return emptyFlow()
    return flow.map { layout -> GlassEvent("homeLayout", homeLayoutJson(layout)) }
}

/** iOS（HomeLayout.ios.kt）と同じ形にする */
internal fun homeLayoutJson(layout: Any): JsonObject {
    val elements = layout.get("getElements") as List<*>
    val texts = layout.get("getTexts") as List<*>
    val images = layout.get("getImages") as List<*>
    val a = layout.get("getAnimation")
    return buildJsonObject {
        put(
            "placements",
            buildJsonArray {
                elements.forEach { e ->
                    e!!
                    add(
                        buildJsonObject {
                            put("key", e.enumName("getElement"))
                            put("x", e.int("getX"))
                            put("y", e.int("getY"))
                            put("visible", e.bool("getVisible"))
                        },
                    )
                }
            },
        )
        put(
            "elements",
            buildJsonArray {
                elements.forEach { e ->
                    e!!
                    add(
                        buildJsonObject {
                            put("element", e.enumName("getElement"))
                            put("visible", e.bool("getVisible"))
                            put("custom", e.bool("getCustom"))
                            put("x", e.int("getX"))
                            put("y", e.int("getY"))
                            put("width", e.int("getWidth"))
                            put("height", e.int("getHeight"))
                        },
                    )
                }
            },
        )
        put(
            "texts",
            buildJsonArray {
                texts.forEach { t ->
                    t!!
                    add(
                        buildJsonObject {
                            put("id", t.int("getId"))
                            put("font", t.enumName("getFont"))
                            put("x", t.int("getX"))
                            put("y", t.int("getY"))
                            put("width", t.int("getWidth"))
                            put("height", t.int("getHeight"))
                        },
                    )
                }
            },
        )
        put(
            "images",
            buildJsonArray {
                images.forEach { i ->
                    i!!
                    add(
                        buildJsonObject {
                            put("id", i.int("getId"))
                            put("x", i.int("getX"))
                            put("y", i.int("getY"))
                            put("width", i.int("getWidth"))
                            put("height", i.int("getHeight"))
                        },
                    )
                }
            },
        )
        put(
            "animation",
            if (a == null) {
                JsonObject(emptyMap())
            } else {
                buildJsonObject {
                    put("x", a.int("getX"))
                    put("y", a.int("getY"))
                    put("width", a.int("getWidth"))
                    put("height", a.int("getHeight"))
                    put("intervalMs", a.int("getIntervalMs"))
                }
            },
        )
    }
}
