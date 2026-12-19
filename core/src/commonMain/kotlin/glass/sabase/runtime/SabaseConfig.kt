package glass.sabase.runtime

import glass.sabase.platform.readBundledBytes
import glass.sabase.platform.readBundledText
import glass.sabase.plugin.PluginOrigins
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** アプリに同梱したプラグイン。path は同梱フォルダ（sabase/）からの相対パス（例: plugins/showcase/index.html） */
data class BundledPlugin(val title: String, val path: String, val description: String = "") {
    /** プラグインのフォルダ（path のフォルダ。例: plugins/showcase/）。このフォルダの中だけが配られる */
    val folder: String get() = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }

    /** 動かすときに渡すもの（[glass.sabase.plugin.PluginWebView] に渡す）。このプラグインだけの出どころで動く */
    fun toPlugin(): RunningPlugin {
        val label = PluginOrigins.label("b", folder.trimEnd('/').replace('/', '-').ifEmpty { "root" })
        val base = folder
        PluginOrigins.register(label) { p -> readBundledBytes(base + p) }
        return RunningPlugin(title, PluginOrigins.url(label, path.removePrefix(folder)), storedId = null)
    }
}

/**
 * アプリごとの設定。アプリの app.json（同梱フォルダの sabase/app.json）から読む（[loadSabaseConfig]）。
 * @param appName アプリの名前
 * @param bundledPlugins アプリに同梱したプラグインの一覧
 * @param allowUrlInput URL を入れて任意のプラグインを開けるようにするか（画面を作るアプリが見る）
 */
data class SabaseConfig(
    val appName: String,
    val bundledPlugins: List<BundledPlugin> = emptyList(),
    val allowUrlInput: Boolean = true,
)

/**
 * app.json を読む。無い・読めないときは同梱プラグインなし・URL 入力ありにする。
 * ```
 * { "appName": "...", "allowUrlInput": true,
 *   "plugins": [{ "title": "...", "path": "plugins/xxx/index.html", "description": "..." }] }
 * ```
 */
fun loadSabaseConfig(): SabaseConfig = parseSabaseConfig(readBundledText("app.json"))

fun parseSabaseConfig(json: String?): SabaseConfig {
    val fallback = SabaseConfig(appName = "sabase")
    if (json == null) return fallback
    return try {
        val o = Json.parseToJsonElement(json).jsonObject
        SabaseConfig(
            appName = o["appName"]?.jsonPrimitive?.content ?: fallback.appName,
            bundledPlugins = (o["plugins"] as? JsonArray)?.map {
                val a = it.jsonObject
                BundledPlugin(
                    title = a["title"]?.jsonPrimitive?.content ?: "",
                    path = a["path"]?.jsonPrimitive?.content ?: "index.html",
                    description = a["description"]?.jsonPrimitive?.content ?: "",
                )
            } ?: emptyList(),
            allowUrlInput = o["allowUrlInput"]?.jsonPrimitive?.booleanOrNull ?: true,
        )
    } catch (e: Exception) {
        fallback.copy(appName = "sabase（app.json が読めない: ${e.message}）")
    }
}

/** URL のプラグイン（開発サーバーなど）。スキームが無ければ http:// を付ける。その URL の出どころで動く */
fun urlPlugin(url: String, title: String = url): RunningPlugin {
    val t = url.trim()
    val u = if (t.contains("://")) t else "http://$t"
    return RunningPlugin(if (title == url) u else title, u, storedId = null)
}
