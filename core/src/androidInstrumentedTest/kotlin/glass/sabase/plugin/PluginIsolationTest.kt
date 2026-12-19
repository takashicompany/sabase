package glass.sabase.plugin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import glass.sabase.bridge.GlassCommands
import glass.sabase.platform.appContext
import glass.sabase.runtime.GlassLink
import glass.sabase.runtime.GlassLinkStatus
import glass.sabase.runtime.RunningPlugin
import glass.sabase.runtime.SabaseHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PluginWebView を置くだけの画面 */
class TestActivity : ComponentActivity() {
    var plugin by mutableStateOf<RunningPlugin?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            plugin?.let { p -> key(p) { PluginWebView(p, Modifier.fillMaxSize(), host = PluginIsolationTest.host) } }
        }
    }
}

/**
 * 本物の WebView（PluginWebView・OffscreenPlugin）で、プラグイン同士の隔離と許可の問い合わせを確かめる。
 * プラグインは sabera.js の sendEmptyScreenContent で結果を返し、それをグラスの命令の記録から読む。
 */
@RunWith(AndroidJUnit4::class)
class PluginIsolationTest {
    companion object {
        lateinit var host: SabaseHost
    }

    /** グラスへの命令を記録するだけ（sendEmptyScreenContent の中身を集める） */
    private val shown = Collections.synchronizedList(mutableListOf<String>())
    private val commands = Proxy.newProxyInstance(GlassCommands::class.java.classLoader, arrayOf(GlassCommands::class.java)) { self, m, args ->
        when (m.name) {
            "equals" -> self === args!![0]
            "hashCode" -> System.identityHashCode(self)
            "toString" -> "RecordingCommands"
            "getEvents" -> emptyFlow<Any>()
            "sendEmptyScreenContent" -> { shown += args!![0] as String; Unit }
            else -> Unit
        }
    } as GlassCommands

    private lateinit var scenario: ActivityScenario<TestActivity>
    private val asked = Collections.synchronizedList(mutableListOf<String>())

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        appContext = ctx.applicationContext
        PluginOrigins.registerShared("sdk/") { p -> if (p == "sabera.js") TEST_SABERA_JS.encodeToByteArray() else null }
        val dir = ctx.cacheDir.resolve("isolation-${System.nanoTime()}").absolutePath.toPath()
        val link = object : GlassLink {
            override val status = MutableStateFlow(GlassLinkStatus(commands, connected = true, paused = false))
        }
        host = SabaseHost("android", FileSystem.SYSTEM, dir, link, null, emptyList(), CoroutineScope(SupervisorJob() + Dispatchers.Main), { System.currentTimeMillis() })
        scenario = ActivityScenario.launch(TestActivity::class.java)
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    private fun page(body: String) = """<!doctype html><html><body><script src="../../sdk/sabera.js"></script>
<script>
window.onerror = function(m){ console.log('page error: ' + m); };
function report(s){ console.log('report ' + s); sabera.ready().then(function(){ sabera.sendEmptyScreenContent(String(s)); }); }
$body
</script></body></html>""".encodeToByteArray()

    private fun open(p: RunningPlugin?) {
        scenario.onActivity { it.plugin = p }
        // 閉じたことが画面に反映されてから次を開く（続けて同じプラグインを開いても作り直されるように）
        if (p == null) Thread.sleep(800)
    }

    private fun awaitShown(prefix: String, timeoutMs: Long = 15_000): String {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            synchronized(shown) { shown.firstOrNull { it.startsWith(prefix) } }?.let { found ->
                shown.remove(found)
                return found.removePrefix(prefix)
            }
            Thread.sleep(100)
        }
        error("プラグインから $prefix が届かなかった。届いたもの: $shown")
    }

    private fun save(id: String, files: Map<String, ByteArray>): RunningPlugin {
        var p: RunningPlugin? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            host.store.save(id, id, files)
            p = host.storedPlugin(id)
        }
        return p!!
    }

    @Test
    fun pluginsCannotReadEachOthersStorageOrFiles() {
        val a = save(
            "iso-a",
            mapOf(
                "index.html" to page(
                    """var before = localStorage.getItem('secret');
localStorage.setItem('secret', 'A-data');
document.cookie = 'shared=A; Domain=invalid; path=/';
document.cookie = 'own=A; path=/';
report('A:' + before + '|' + document.cookie);""",
                ),
                "leak.js" to "window.leak = 'A-file';".encodeToByteArray(),
            ),
        )
        val aOrigin = a.url.substringBefore("/index.html")
        val b = save(
            "iso-b",
            mapOf(
                "index.html" to page(
                    """var s = document.createElement('script');
s.src = '$aOrigin/leak.js';
s.onload = s.onerror = function(){
  fetch('$aOrigin/index.html').then(function(r){ return r.status; }, function(){ return 'blocked'; }).then(function(st){
    report('B:' + localStorage.getItem('secret') + '|' + document.cookie + '|' + (window.leak || 'none') + '|' + st);
  });
};
document.body.appendChild(s);""",
                ),
            ),
        )
        open(a)
        assertEquals("null|own=A", awaitShown("A:"))
        open(b)
        val r = awaitShown("B:").split('|')
        assertEquals("null", r[0], "B から A の localStorage が見えた")
        assertEquals("", r[1], "B から A の cookie が見えた")
        assertEquals("none", r[2], "B が A のファイルを読み込めた")
        assertTrue(r[3] == "blocked" || r[3] == "404", "B が A のファイルを取れた: ${r[3]}")
        // A をもう一度開くと、A の保存データは残っている
        open(null)
        open(a)
        assertEquals("A-data|own=A", awaitShown("A:"))
    }

    @Test
    fun offscreenRunDoesNotTouchTheRealPluginStorage() {
        val files = mapOf(
            "index.html" to page(
                """var before = localStorage.getItem('secret');
localStorage.setItem('secret', 'value-' + location.host.split('.')[0].slice(7, 9));
report('R:' + before);""",
            ),
        )
        val real = save("iso-real", files)
        open(real)
        assertEquals("null", awaitShown("R:"))
        open(null)

        // 同じファイルを試運転する。本番の保存データは見えず、書いても本番には残らない
        var off: OffscreenPlugin? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            off = OffscreenPlugin(files, commands).also { it.load() }
        }
        assertEquals("null", awaitShown("R:"))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { off!!.close() }

        open(real)
        assertEquals("value-s-", awaitShown("R:"))
    }

    @Test
    fun permissionIsDeniedUnlessTheAppAnswersYes() {
        val p = save(
            "iso-mic",
            mapOf(
                "index.html" to page(
                    """console.log('gum start');
navigator.mediaDevices.getUserMedia({ audio: true })
  .then(function(){ report('M:granted'); }, function(e){ report('M:' + e.name); });""",
                ),
            ),
        )
        // アプリが答えない（尋ねる口が無い）→ 断る
        host.permissionHandler = null
        open(p)
        assertEquals("NotAllowedError", awaitShown("M:"))
        open(null)

        // アプリが「使わせない」と答える → 断る。どのプラグインが何を求めたかがアプリに届く
        host.permissionHandler = PluginPermissionHandler { plugin, kind, answer ->
            asked += "${plugin.storedId}:$kind"
            answer(false)
        }
        open(p)
        assertEquals("NotAllowedError", awaitShown("M:"))
        assertEquals(listOf("iso-mic:MICROPHONE"), asked.toList())
        host.permissionHandler = null
    }

    @Test
    fun framesFromOtherOriginsGetNoBridge() {
        val p = save(
            "iso-frame",
            mapOf(
                "index.html" to page(
                    """window.addEventListener('message', function(e){ report('F:' + e.data); });
var f = document.createElement('iframe');
f.setAttribute('sandbox', 'allow-scripts');
f.srcdoc = "<script>var has = typeof window.SaberaNative; if (has !== 'undefined') { try { SaberaNative.postMessage(JSON.stringify({sabera:1,kind:'call',id:99,method:'sendEmptyScreenContent',args:{content:'X:from-frame'}})); } catch (e) {} } parent.postMessage(has, '*');<\/script>";
document.body.appendChild(f);""",
                ),
            ),
        )
        open(p)
        assertEquals("undefined", awaitShown("F:"))
        Thread.sleep(500)
        assertTrue(shown.none { it.startsWith("X:") }, "別の出どころの枠から命令が届いた")
    }
}
