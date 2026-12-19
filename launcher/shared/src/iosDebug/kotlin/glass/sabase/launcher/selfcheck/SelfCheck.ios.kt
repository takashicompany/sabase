package glass.sabase.launcher.selfcheck

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import glass.sabase.plugin.OffscreenPlugin
import glass.sabase.plugin.PluginPermissionHandler
import glass.sabase.plugin.PluginWebView
import glass.sabase.runtime.GlassLink
import glass.sabase.runtime.GlassLinkStatus
import glass.sabase.runtime.RunningPlugin
import glass.sabase.runtime.SabaseHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSDate
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIViewController

/**
 * 確認用（デバッグビルドだけ）: 本物の WebView で、プラグイン同士の隔離と許可の問い合わせを確かめる。
 * Android の sabase の端末テスト（PluginIsolationTest）と同じことを iOS で行い、結果をコンソールに
 * `[selfcheck] PASS ...` / `[selfcheck] FAIL ...`、最後に `[selfcheck] DONE pass=<n> fail=<n>` と出す。
 */
fun SelfCheckViewController(): UIViewController = ComposeUIViewController { SelfCheck() }

private fun now(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

@Composable
private fun SelfCheck() {
    val commands = remember { RecordingCommands() }
    val host = remember {
        val link = object : GlassLink {
            override val status = MutableStateFlow(GlassLinkStatus(commands, connected = true, paused = false))
        }
        val dir = (NSTemporaryDirectory() + "selfcheck-" + now()).toPath()
        SabaseHost("ios", FileSystem.SYSTEM, dir, link, null, emptyList(), CoroutineScope(SupervisorJob() + Dispatchers.Main), { now() })
    }
    var plugin by remember { mutableStateOf<RunningPlugin?>(null) }
    var status by remember { mutableStateOf("確認しています…") }

    LaunchedEffect(Unit) {
        var pass = 0
        var fail = 0
        fun check(name: String, ok: Boolean, detail: String) {
            if (ok) pass++ else fail++
            println("[selfcheck] ${if (ok) "PASS" else "FAIL"} $name: $detail")
        }
        suspend fun shown(prefix: String, timeoutMs: Long = 15_000): String? {
            val end = now() + timeoutMs
            while (now() < end) {
                val hit = commands.calls.firstOrNull { it.method == "sendEmptyScreenContent" && (it.args[0] as String).startsWith(prefix) }
                if (hit != null) {
                    commands.calls.remove(hit)
                    return (hit.args[0] as String).removePrefix(prefix)
                }
                delay(100)
            }
            return null
        }
        suspend fun open(p: RunningPlugin?) {
            plugin = p
            if (p == null) delay(800)
        }
        fun page(body: String) = """<!doctype html><html><body><script src="../../sdk/sabera.js"></script>
<script>
function report(s){ sabera.ready().then(function(){ sabera.sendEmptyScreenContent(String(s)); }); }
$body
</script></body></html>""".encodeToByteArray()

        // 1. 保存データとファイルの隔離
        host.store.save("iso-a", "iso-a", mapOf(
            "index.html" to page("var b = localStorage.getItem('secret'); localStorage.setItem('secret', 'A-data'); report('A:' + b);"),
            "leak.js" to "window.leak = 'A-file';".encodeToByteArray(),
        ))
        val a = host.storedPlugin("iso-a")!!
        val aOrigin = a.url.substringBefore("/index.html")
        host.store.save("iso-b", "iso-b", mapOf(
            "index.html" to page(
                """var s = document.createElement('script'); s.src = '$aOrigin/leak.js';
s.onload = s.onerror = function(){
  fetch('$aOrigin/index.html').then(function(r){ return r.status; }, function(){ return 'blocked'; }).then(function(st){
    report('B:' + localStorage.getItem('secret') + '|' + (window.leak || 'none') + '|' + st);
  });
};
document.body.appendChild(s);""",
            ),
        ))
        val b = host.storedPlugin("iso-b")!!
        open(a)
        check("A を開く", shown("A:") == "null", "最初は空")
        open(b)
        val rb = shown("B:")?.split('|')
        check("B から A の localStorage", rb?.getOrNull(0) == "null", "$rb")
        check("B から A のファイル（script）", rb?.getOrNull(1) == "none", "$rb")
        check("B から A のファイル（fetch）", rb?.getOrNull(2) == "blocked" || rb?.getOrNull(2) == "404", "$rb")
        open(null)
        open(a)
        check("A の保存データは残る", shown("A:") == "A-data", "A を開き直す")
        open(null)

        // 2. 試運転は本番の保存データに触れない
        val files = mapOf("index.html" to page("var b = localStorage.getItem('secret'); localStorage.setItem('secret', 'T'); report('T:' + b);"))
        host.store.save("iso-t", "iso-t", files)
        val t = host.storedPlugin("iso-t")!!
        open(t)
        check("本番を開く", shown("T:") == "null", "最初は空")
        open(null)
        val off = OffscreenPlugin(files, commands)
        off.load()
        check("試運転から本番の保存データが見えない", shown("T:") == "null", "試運転")
        off.close()
        open(t)
        check("試運転の書き込みが本番に残らない", shown("T:") == "T", "本番は自分が書いた T のまま")
        open(null)

        // 3. 許可はアプリが答えなければ断る
        host.store.save("iso-mic", "iso-mic", mapOf(
            "index.html" to page(
                """if (!navigator.mediaDevices) { report('M:unavailable'); } else {
navigator.mediaDevices.getUserMedia({ audio: true }).then(function(){ report('M:granted'); }, function(e){ report('M:' + e.name); }); }""",
            ),
        ))
        val m = host.storedPlugin("iso-mic")!!
        host.permissionHandler = null
        open(m)
        val r1 = shown("M:")
        check("答えが無ければマイクを断る", r1 != "granted" && r1 != null, "$r1")
        open(null)
        val asked = mutableListOf<String>()
        host.permissionHandler = PluginPermissionHandler { p, kind, answer ->
            asked += "${p.storedId}:$kind"
            answer(false)
        }
        open(m)
        val r2 = shown("M:")
        check("「使わせない」ならマイクを断る", r2 != "granted" && r2 != null, "$r2 asked=$asked")
        host.permissionHandler = null
        open(null)

        // 4. 別の出どころの枠には命令の口が無い
        host.store.save("iso-frame", "iso-frame", mapOf(
            "index.html" to page(
                """window.addEventListener('message', function(e){ report('F:' + e.data); });
var f = document.createElement('iframe'); f.setAttribute('sandbox', 'allow-scripts');
f.srcdoc = "<script>var h = window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.sabera; if (h) { try { h.postMessage(JSON.stringify({sabera:1,kind:'call',id:99,method:'sendEmptyScreenContent',args:{content:'X:from-frame'}})); } catch (e) {} } parent.postMessage(h ? 'has-handler' : 'none', '*');<\/script>";
document.body.appendChild(f);""",
            ),
        ))
        open(host.storedPlugin("iso-frame"))
        val rf = shown("F:")
        delay(800)
        val leaked = commands.calls.any { it.method == "sendEmptyScreenContent" && (it.args[0] as String).startsWith("X:") }
        check("別の出どころの枠からの命令は届かない", rf != null && !leaked, "frame=$rf leaked=$leaked")
        open(null)

        println("[selfcheck] DONE pass=$pass fail=$fail")
        status = "終わり: pass=$pass fail=$fail"
    }

    Column(Modifier.fillMaxSize()) {
        Text(status, Modifier.height(80.dp))
        plugin?.let { p -> key(p) { PluginWebView(p, Modifier.fillMaxWidth().height(400.dp), host = host) } }
    }
}
