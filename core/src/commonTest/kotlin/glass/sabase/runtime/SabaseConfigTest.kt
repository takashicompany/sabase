package glass.sabase.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SabaseConfigTest {
    @Test
    fun readsBundledPlugins() {
        val c = parseSabaseConfig(
            """{ "appName": "A", "allowUrlInput": false,
                "plugins": [{ "title": "T", "path": "plugins/t/index.html", "description": "d" }] }""",
        )
        assertEquals("A", c.appName)
        assertFalse(c.allowUrlInput)
        assertEquals(listOf(BundledPlugin("T", "plugins/t/index.html", "d")), c.bundledPlugins)
        val p = c.bundledPlugins[0].toPlugin()
        assertEquals("T", p.title)
        assertTrue(p.url.endsWith("/index.html"))
        assertTrue(p.url.contains("b-plugins-t"), p.url) // このプラグインだけの出どころ
        assertNull(p.storedId)
    }

    @Test
    fun missingOrBrokenConfigFallsBack() {
        assertEquals(SabaseConfig("sabase"), parseSabaseConfig(null))
        val broken = parseSabaseConfig("{")
        assertTrue(broken.appName.startsWith("sabase（"))
        assertTrue(broken.bundledPlugins.isEmpty())
    }

    @Test
    fun urlPluginAddsScheme() {
        assertEquals("http://192.168.0.2:5173/", urlPlugin("192.168.0.2:5173/").url)
        assertEquals("https://x/", urlPlugin("https://x/").url)
    }
}
