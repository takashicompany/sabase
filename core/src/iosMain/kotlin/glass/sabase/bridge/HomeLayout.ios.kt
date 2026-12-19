package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import app.jigglass.glass.PacketCommandUtils.HomeLayoutKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal actual fun sendHomeLayoutPlatform(cm: CommandManager, placements: List<HomeLayoutPlacement>) {
    cm.sendHomeLayout(
        placements.map { p ->
            HomeLayoutKey.Placement(
                element = enumByName<HomeLayoutKey.Element>(p.key, "key"),
                x = p.x,
                y = p.y,
                visible = p.visible,
            )
        },
    )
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
    cm.sendHomeLayoutText(id, enumByName<HomeLayoutKey.TextFont>(font, "font"), x, y, width, height, text)
}

internal actual fun homeLayoutEvents(cm: CommandManager): Flow<GlassEvent> = cm.homeLayout.map { layout ->
    GlassEvent(
        "homeLayout",
        buildJsonObject {
            // sabera.js の決まり（placements: [{ key, x, y, visible }]）
            put(
                "placements",
                buildJsonArray {
                    layout.elements.forEach { e ->
                        add(
                            buildJsonObject {
                                put("key", e.element.name)
                                put("x", e.x)
                                put("y", e.y)
                                put("visible", e.visible)
                            },
                        )
                    }
                },
            )
            // SDK の応答の残り（そのままの名前で渡す）
            put(
                "elements",
                buildJsonArray {
                    layout.elements.forEach { e ->
                        add(
                            buildJsonObject {
                                put("element", e.element.name)
                                put("visible", e.visible)
                                put("custom", e.custom)
                                put("x", e.x)
                                put("y", e.y)
                                put("width", e.width)
                                put("height", e.height)
                            },
                        )
                    }
                },
            )
            put(
                "texts",
                buildJsonArray {
                    layout.texts.forEach { t ->
                        add(
                            buildJsonObject {
                                put("id", t.id)
                                put("font", t.font.name)
                                put("x", t.x)
                                put("y", t.y)
                                put("width", t.width)
                                put("height", t.height)
                            },
                        )
                    }
                },
            )
            put(
                "images",
                buildJsonArray {
                    layout.images.forEach { i ->
                        add(
                            buildJsonObject {
                                put("id", i.id)
                                put("x", i.x)
                                put("y", i.y)
                                put("width", i.width)
                                put("height", i.height)
                            },
                        )
                    }
                },
            )
            val a = layout.animation
            put(
                "animation",
                if (a == null) {
                    JsonObject(emptyMap())
                } else {
                    buildJsonObject {
                        put("x", a.x)
                        put("y", a.y)
                        put("width", a.width)
                        put("height", a.height)
                        put("intervalMs", a.intervalMs)
                    }
                },
            )
        },
    )
}
