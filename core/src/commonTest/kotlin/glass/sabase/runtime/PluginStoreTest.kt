package glass.sabase.runtime

import glass.sabase.plugin.PluginOrigins
import glass.sabase.store.PluginStore
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginStoreTest {
    private var now = 1000L
    private fun store(fs: FakeFileSystem = FakeFileSystem()) = PluginStore(fs, "/data/store".toPath()) { now++ }

    private fun files(vararg p: Pair<String, String>) = p.associate { it.first to it.second.encodeToByteArray() }

    @Test
    fun saveListReadDelete() {
        val fs = FakeFileSystem()
        val s = store(fs)
        assertTrue(s.list().isEmpty())
        s.save("pm-a", "A", files("index.html" to "<p>a</p>", "lib/util.js" to "x=1"), description = "first")
        s.save("pm-b", "B", files("index.html" to "<p>b</p>"))
        assertEquals(listOf("pm-b", "pm-a"), s.list().map { it.id }) // 新しい順
        assertEquals("first", s.get("pm-a")!!.description)
        assertEquals(setOf("index.html", "lib/util.js"), s.readFiles("pm-a").keys)
        assertContentEquals("x=1".encodeToByteArray(), s.readFile("pm-a", "lib/util.js"))

        // 別の PluginStore（アプリを起動し直した）でも読める
        val again = store(fs)
        assertEquals(setOf("pm-a", "pm-b"), again.list().map { it.id }.toSet())

        assertTrue(s.delete("pm-a"))
        assertNull(s.get("pm-a"))
        assertFalse(s.delete("pm-a"))
        assertEquals(listOf("pm-b"), s.plugins.value.map { it.id })
    }

    @Test
    fun replaceKeepsOnlyNewFiles() {
        val s = store()
        s.save("p", "v1", files("index.html" to "1", "old.js" to "o"))
        s.save("p", "v2", files("index.html" to "2"))
        assertEquals("v2", s.get("p")!!.title)
        assertEquals(setOf("index.html"), s.readFiles("p").keys)
        assertEquals(1, s.list().size)
    }

    @Test
    fun rejectsBadIdsAndPaths() {
        val s = store()
        assertFailsWith<IllegalArgumentException> { s.save("../x", "x", files("index.html" to "")) }
        assertFailsWith<IllegalArgumentException> { s.save("ok", "x", files("../escape.html" to "", "index.html" to "")) }
        assertFailsWith<IllegalArgumentException> { s.save("ok", "x", files("/abs.html" to "", "index.html" to "")) }
        assertFailsWith<IllegalArgumentException> { s.save("ok", "x", files("main.js" to "")) } // entry が無い
        assertNull(s.readFile("ok", "../../etc/passwd"))
    }

    @Test
    fun eachStoredPluginHasItsOwnOrigin() {
        val fs = FakeFileSystem()
        val host = TestHosts.host(fs)
        host.start()
        host.store.save("demo", "Demo", files("index.html" to "<b>hi</b>", "js/app.js" to "1"))
        host.store.save("other", "Other", files("index.html" to "<i>o</i>"))
        val p = host.storedPlugin("demo")!!
        val o = host.storedPlugin("other")!!
        assertEquals("demo", p.storedId)
        assertEquals("Demo", p.title)
        assertTrue(p.url.endsWith("/index.html"))
        val a = labelOf(p.url)
        val b = labelOf(o.url)
        assertTrue(a != b)
        assertContentEquals("<b>hi</b>".encodeToByteArray(), PluginOrigins.resolve(a, "index.html"))
        assertContentEquals("<b>hi</b>".encodeToByteArray(), PluginOrigins.resolve(a, ""))
        assertContentEquals("1".encodeToByteArray(), PluginOrigins.resolve(a, "js/app.js?v=2"))
        assertNull(PluginOrigins.resolve(a, "missing.js"))
        assertNull(PluginOrigins.resolve(a, "../other/index.html"))
        // 他のプラグインの出どころからは、そのプラグインのファイルしか見えない
        assertContentEquals("<i>o</i>".encodeToByteArray(), PluginOrigins.resolve(b, "index.html"))
        assertNull(PluginOrigins.resolve(b, "js/app.js"))
        assertNull(host.storedPlugin("nothing"))
    }

    @Test
    fun crashWhileReplacingKeepsOldOrNewVersion() {
        val fs = FakeFileSystem()
        store(fs).save("p", "v1", files("index.html" to "1"))
        // 入れ替えの2回目の移動（新しい版を置く）で落ちる
        val crashing = CrashingFileSystem(fs, failOnMove = 2)
        assertFailsWith<IllegalStateException> { PluginStore(crashing, "/data/store".toPath()) { now++ }.save("p", "v2", files("index.html" to "2")) }
        assertFalse(fs.exists("/data/store/p".toPath())) // 今の版の場所は空
        // 次に開いたとき、前の版が戻る
        val again = store(fs)
        assertEquals("v1", again.get("p")!!.title)
        assertContentEquals("1".encodeToByteArray(), again.readFile("p", "index.html"))
        assertTrue(fs.list("/data/store".toPath()).none { it.name.startsWith(".") })
    }

    @Test
    fun crashWhileWritingNewFilesKeepsOldVersion() {
        val fs = FakeFileSystem()
        store(fs).save("p", "v1", files("index.html" to "1"))
        val crashing = CrashingFileSystem(fs, failOnMove = 1)
        assertFailsWith<IllegalStateException> { PluginStore(crashing, "/data/store".toPath()) { now++ }.save("p", "v2", files("index.html" to "2")) }
        val again = store(fs)
        assertEquals("v1", again.get("p")!!.title)
        assertTrue(fs.list("/data/store".toPath()).none { it.name.startsWith(".") })
    }

    private fun labelOf(url: String): String =
        url.substringAfter("://").substringBefore('/').removePrefix("sabase-").removeSuffix(".invalid")
}

/** n 回目の atomicMove で落ちる（アプリが落ちたのと同じく、そこで止まる） */
private class CrashingFileSystem(delegate: FileSystem, private val failOnMove: Int) : ForwardingFileSystem(delegate) {
    private var moves = 0

    override fun atomicMove(source: Path, target: Path) {
        moves++
        check(moves != failOnMove) { "crash" }
        super.atomicMove(source, target)
    }
}
