package glass.sabase.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import glass.sabase.platform.WebViewController
import glass.sabase.plugin.PluginWebView
import glass.sabase.runtime.RunningPlugin
import glass.sabase.runtime.SabaseHost

/** プラグインを全画面で動かす。上に小さなバー（戻る・接続・再読み込み）、下に sabase のプラグインの WebView */
@Composable
internal fun PluginScreen(plugin: RunningPlugin, host: SabaseHost, onClose: () -> Unit) {
    val controller = remember(plugin) { WebViewController() }
    val title = plugin.title
    val connection = host.connection
    var showConnection by remember { mutableStateOf(false) }
    val client = connection?.client?.collectAsState()?.value

    BackHandler(enabled = true) { if (!controller.goBack()) onClose() }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onClose) { Text("← 戻る") }
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (connection != null) {
                    val (label, color) = connectionLabel(connection)
                    TextButton(onClick = { showConnection = true }) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                        Text(if (client != null) " 接続" else " 未接続", style = MaterialTheme.typography.bodySmall)
                    }
                    if (showConnection) {
                    AlertDialog(
                        onDismissRequest = { showConnection = false },
                        confirmButton = { TextButton(onClick = { showConnection = false }) { Text("閉じる") } },
                        text = { ConnectionPanel(connection) },
                        title = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                    )
                    }
                }
                TextButton(onClick = { controller.reload() }) { Text("↻") }
            }
        }
        PluginWebView(
            plugin = plugin,
            controller = controller,
            host = host,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
