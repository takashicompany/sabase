package glass.sabase.store

import glass.sabase.plugin.PluginOrigins
import glass.sabase.runtime.RunningPlugin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

/** 端末で作って保存したプラグイン（ファイルは [PluginStore.readFiles] で読む） */
@Serializable
data class StoredPlugin(
    val id: String,
    val title: String,
    val description: String = "",
    /** 最初に開く HTML（プラグインのフォルダからのパス） */
    val entry: String = "index.html",
    val updatedAt: Long = 0,
)

/**
 * 端末で作ったプラグインの保存場所。1つのプラグインは複数のファイルを持てる。
 * 保存したプラグインはそれぞれ自分だけの出どころで動く（[PluginOrigins]）。
 * プラグインのフォルダ直下の HTML からは `../../sdk/sabera.js`（または `/sdk/sabera.js`）で sabera.js を読める。
 *
 * 並び: <root>/<id>/meta.json と <root>/<id>/files/<パス>
 */
class PluginStore(private val fs: FileSystem, private val root: Path, private val clock: () -> Long) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val _plugins = MutableStateFlow<List<StoredPlugin>>(emptyList())

    /** 保存したプラグインの一覧（新しい順）。保存・削除で変わる */
    val plugins: StateFlow<List<StoredPlugin>> = _plugins.asStateFlow()

    init {
        recover()
        _plugins.value = scan()
    }

    /**
     * 保存する（同じ id があれば置き換える）。files のキーはプラグインのフォルダからのパス。
     * 書き終わってから入れ替えるので、途中で落ちても前の版が残る。
     */
    fun save(
        id: String,
        title: String,
        files: Map<String, ByteArray>,
        entry: String = "index.html",
        description: String = "",
    ): StoredPlugin {
        require(isValidId(id)) { "id は英数字・-・_ の64文字まで: $id" }
        require(entry in files) { "entry のファイルが無い: $entry" }
        files.keys.forEach { require(isValidPath(it)) { "使えないパス: $it" } }
        val meta = StoredPlugin(id, title, description, entry, clock())
        val tmp = root / ".tmp-$id"
        fs.deleteRecursively(tmp)
        fs.createDirectories(tmp / "files")
        for ((path, data) in files) {
            val p = tmp / "files" / path
            p.parent?.let { fs.createDirectories(it) }
            fs.write(p) { write(data) }
        }
        fs.write(tmp / "meta.json") { writeUtf8(json.encodeToString(StoredPlugin.serializer(), meta)) }
        val dir = root / id
        val old = root / ".old-$id"
        fs.deleteRecursively(old)
        // ここから先で落ちても、次に開いたとき recover が前の版（.old）か新しい版のどちらかを戻す
        if (fs.exists(dir)) fs.atomicMove(dir, old)
        fs.atomicMove(tmp, dir)
        fs.deleteRecursively(old)
        _plugins.value = scan()
        return meta
    }

    fun list(): List<StoredPlugin> = _plugins.value

    fun get(id: String): StoredPlugin? = _plugins.value.firstOrNull { it.id == id }

    /** ファイルを全部読む（パス → 中身） */
    fun readFiles(id: String): Map<String, ByteArray> {
        if (!isValidId(id)) return emptyMap()
        val base = root / id / "files"
        if (!fs.exists(base)) return emptyMap()
        return fs.listRecursively(base)
            .filter { fs.metadataOrNull(it)?.isRegularFile == true }
            .associate { it.relativeTo(base).segments.joinToString("/") to fs.read(it) { readByteArray() } }
    }

    /** 1つのファイルを読む。無い・パスが不正なら null */
    fun readFile(id: String, path: String): ByteArray? {
        if (!isValidId(id) || !isValidPath(path)) return null
        val p = root / id / "files" / path
        return if (fs.metadataOrNull(p)?.isRegularFile == true) fs.read(p) { readByteArray() } else null
    }

    fun delete(id: String): Boolean {
        if (!isValidId(id)) return false
        val dir = root / id
        if (!fs.exists(dir)) return false
        fs.deleteRecursively(dir)
        _plugins.value = scan()
        return true
    }

    /** 動かすときに渡すもの（[glass.sabase.plugin.PluginWebView] に渡す）。無ければ null */
    fun toPlugin(id: String): RunningPlugin? {
        val p = get(id) ?: return null
        val label = PluginOrigins.label("s", id)
        PluginOrigins.register(label) { path -> readFile(id, path) }
        return RunningPlugin(p.title, PluginOrigins.url(label, p.entry), storedId = id)
    }

    /**
     * 保存の途中で落ちたときの後始末。
     * - 新しい版に入れ替える途中（今の版が無く、前の版 .old-<id> がある）なら前の版を戻す
     * - 書きかけ（.tmp-<id>）は消す
     */
    private fun recover() {
        if (!fs.exists(root)) return
        for (p in fs.list(root)) {
            val name = p.name
            when {
                name.startsWith(".old-") -> {
                    val dir = root / name.removePrefix(".old-")
                    if (fs.exists(dir)) fs.deleteRecursively(p) else runCatching { fs.atomicMove(p, dir) }
                }
                name.startsWith(".tmp-") -> fs.deleteRecursively(p)
            }
        }
    }

    private fun scan(): List<StoredPlugin> {
        if (!fs.exists(root)) return emptyList()
        return fs.list(root)
            .filter { !it.name.startsWith(".") }
            .mapNotNull { dir ->
                val m = dir / "meta.json"
                runCatching { json.decodeFromString(StoredPlugin.serializer(), fs.read(m) { readUtf8() }) }.getOrNull()
            }
            .sortedByDescending { it.updatedAt }
    }

    companion object {
        fun isValidId(id: String): Boolean =
            id.length in 1..64 && id.all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' }

        /** プラグインのフォルダの中だけを指す相対パスか */
        fun isValidPath(path: String): Boolean {
            if (path.isEmpty() || path.length > 200 || path.startsWith("/") || path.contains('\\')) return false
            val parts = path.split('/')
            return parts.none { it.isEmpty() || it == "." || it == ".." || it.contains(':') }
        }
    }
}
