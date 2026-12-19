package glass.sabase.plugin

import glass.sabase.platform.originUrl
import glass.sabase.platform.readBundledBytes
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * プラグインごとの出どころ（オリジン）。
 *
 * 同梱・端末に保存・試運転のどのプラグインも、それぞれ別の出どころ（Android は https://sabase-<名前>.invalid/、
 * iOS は sabase://<名前>/）で動く。保存データ（localStorage など）は出どころごとに分かれるので、
 * 他のプラグインのものは読めない。WebView は自分のプラグインの出どころのファイルしか配らないので、
 * 他のプラグインのファイルも取れない。
 *
 * どの出どころでも /sdk/ の下には共通のファイル（sabera.js）が配られる。
 * プラグインのフォルダ直下の HTML から `../../sdk/sabera.js` と書いても `/sdk/sabera.js` になる。
 */
@OptIn(ExperimentalAtomicApi::class)
object PluginOrigins {
    /** 出どころの名前 → ファイルの配り手（プラグインのフォルダからのパス → 中身） */
    private val sources = AtomicReference(mapOf<String, (String) -> ByteArray?>())
    private val shared = AtomicReference(mapOf<String, (String) -> ByteArray?>("sdk/" to { p -> readBundledBytes("sdk/$p") }))

    /** 出どころの名前。kind は種類（b: 同梱、s: 端末に保存、t: 試運転）。同じ kind と id ならいつも同じ名前 */
    fun label(kind: String, id: String): String {
        val safe = id.lowercase() == id && id.length in 1..48 &&
            id.all { it in 'a'..'z' || it in '0'..'9' || it == '-' } && !id.startsWith("-") && !id.endsWith("-")
        return if (safe) "$kind-$id" else "$kind-h${fnv64(id)}"
    }

    /** 出どころのファイルの配り手を登録する（同じ名前なら置き換える） */
    fun register(label: String, provider: (path: String) -> ByteArray?) = update(sources) { it + (label to provider) }

    fun unregister(label: String) = update(sources) { it - label }

    /** どの出どころにも配る共通のファイル（prefix は "sdk/" など）。テストで差し替えるときにも使う */
    fun registerShared(prefix: String, provider: (path: String) -> ByteArray?) = update(shared) { it + (prefix to provider) }

    /** その出どころで path を開く URL */
    fun url(label: String, path: String): String = originUrl(label) + "/" + path.trimStart('/')

    /** 出どころの URL の頭（末尾の / なし） */
    fun origin(label: String): String = originUrl(label)

    /**
     * label の出どころで path（先頭の / なし、? や # を含んでよい）を配る。無い・不正なら null。
     * 空のパスや / で終わるパスは index.html。
     */
    fun resolve(label: String, path: String): ByteArray? {
        val p = path.trimStart('/').substringBefore('?').substringBefore('#')
        if (!isSafePath(p)) return null
        val file = if (p.isEmpty() || p.endsWith("/")) "${p}index.html" else p
        shared.load().entries.firstOrNull { file.startsWith(it.key) }?.let { return it.value(file.removePrefix(it.key)) }
        val provider = sources.load()[label] ?: return null
        return provider(file)
    }

    private fun isSafePath(p: String): Boolean =
        p.length <= 400 && !p.contains('\\') && p.split('/').none { it == ".." || it == "." || it.contains(':') }

    private inline fun <T> update(ref: AtomicReference<T>, f: (T) -> T) {
        while (true) {
            val cur = ref.load()
            if (ref.compareAndSet(cur, f(cur))) return
        }
    }

    private fun fnv64(s: String): String {
        var h = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        for (b in s.encodeToByteArray()) {
            h = h xor (b.toLong() and 0xff)
            h *= 0x100000001b3L
        }
        return h.toULong().toString(16)
    }
}
