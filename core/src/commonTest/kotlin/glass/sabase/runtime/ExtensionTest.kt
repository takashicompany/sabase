package glass.sabase.runtime

import glass.sabase.bridge.GlassEvent
import glass.sabase.bridge.RecordingCommands
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExtensionTest {
    private class Ext(override val id: String) : SabaseExtension() {
        override val title = "ext $id"
        var started: SabaseHost? = null
        var starts = 0
        override fun onStart(host: SabaseHost) {
            started = host
            starts++
        }
    }

    @Test
    fun extensionsStartOnceWithTheHost() {
        val a = Ext("a")
        val b = Ext("b")
        val host = TestHosts.host(extensions = listOf(a, b))
        host.start()
        host.start()
        assertSame(host, a.started)
        assertSame(host, b.started)
        assertEquals(1, a.starts)
        assertSame(b, host.extension("b"))
        assertNull(host.extension("c"))
    }

    @Test
    fun duplicateOrBadIdsAreRejected() {
        assertFailsWith<IllegalArgumentException> { TestHosts.host(extensions = listOf(Ext("a"), Ext("a"))) }
        assertFailsWith<IllegalArgumentException> { TestHosts.host(extensions = listOf(Ext("a/b"))) }
    }

    @Test
    fun extensionStorage() {
        val host = TestHosts.host(extensions = listOf(Ext("maker")))
        val dir = host.extensionDataDir("maker")
        assertTrue(host.fileSystem.exists(dir))
    }

    @Test
    fun ownershipPluginFirstThenExtension() = runTest(UnconfinedTestDispatcher()) {
        val link = FakeLink()
        val host = TestHosts.host(link = link, scope = backgroundScope)
        val g = host.glasses
        assertNull(g.commands("maker")) // 未接続
        val cmds = RecordingCommands()
        link.set(cmds)
        assertNull(g.commands("maker")) // 宣言していない
        g.claim("maker")
        assertEquals(GlassOwner.Extension("maker"), g.owner.value)
        assertSame(cmds, g.commands("maker"))

        val got = mutableListOf<String>()
        backgroundScope.launch { g.events("maker").collect { got += it.name } }
        cmds.eventFlow.tryEmit(GlassEvent("gesture", buildJsonObject { put("type", "SINGLE_TAP") }))
        assertEquals(listOf("gesture"), got)

        // プラグインが動くとプラグインが使う
        val p = RunningPlugin("P", "u", "id")
        g.pluginStarted(p)
        assertEquals(GlassOwner.Plugin, g.owner.value)
        assertNull(g.commands("maker"))
        cmds.eventFlow.tryEmit(GlassEvent("gesture", buildJsonObject { put("type", "HOLD") }))
        assertEquals(listOf("gesture"), got) // 拡張には届かない

        g.pluginStopped(p)
        assertEquals(GlassOwner.Extension("maker"), g.owner.value)
        assertSame(cmds, g.commands("maker"))

        g.release("maker")
        assertEquals(GlassOwner.None, g.owner.value)
        link.set(null)
        assertNull(g.commands("maker"))
    }
}
