package glass.sabase.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import glass.sabase.notice.Notices
import glass.sabase.runtime.RunningPlugin
import glass.sabase.runtime.SabaseConfig
import glass.sabase.runtime.SabaseHost
import glass.sabase.runtime.urlPlugin
import glass.sabase.platform.KeyValueStore
import glass.sabase.platform.rememberPlatformContext

private const val KEY_SAVED_URLS = "sabase.saved_urls"
private const val KEY_LAST_URL = "sabase.last_url"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    config: SabaseConfig,
    host: SabaseHost,
    onOpen: (RunningPlugin) -> Unit,
    onOpenNotices: () -> Unit,
) {
    val context = rememberPlatformContext()
    val store = remember(context) { KeyValueStore(context) }
    val saved = remember {
        mutableStateListOf<String>().apply {
            addAll(store.getString(KEY_SAVED_URLS)?.lines()?.filter { it.isNotBlank() } ?: emptyList())
        }
    }
    var url by remember { mutableStateOf(store.getString(KEY_LAST_URL) ?: "http://localhost:5173/") }

    fun persist() = store.putString(KEY_SAVED_URLS, saved.joinToString("\n"))
    fun openUrl(target: String) {
        val p = urlPlugin(target)
        store.putString(KEY_LAST_URL, p.url)
        onOpen(p)
    }

    Scaffold(topBar = { TopAppBar(title = { Text(config.appName) }) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                Notices.SAFETY_SHORT,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            host.connection?.let { ConnectionPanel(it) }

            val stored by host.store.plugins.collectAsState()
            if (stored.isNotEmpty()) {
                SectionTitle("この端末で作ったプラグイン")
                stored.forEach { p ->
                    AppRow(title = p.title, subtitle = p.description) { host.storedPlugin(p.id)?.let(onOpen) }
                }
            }

            if (config.bundledPlugins.isNotEmpty()) {
                SectionTitle("同梱のプラグイン")
                config.bundledPlugins.forEach { app ->
                    AppRow(title = app.title, subtitle = app.description.ifEmpty { app.path }) {
                        onOpen(app.toPlugin())
                    }
                }
            }

            if (config.allowUrlInput) {
                SectionTitle("URL を開く")
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("プラグインの URL") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = url.isNotBlank(), onClick = { openUrl(url) }) { Text("開く") }
                    TextButton(enabled = url.isNotBlank(), onClick = {
                        val u = urlPlugin(url).url
                        if (u !in saved) {
                            saved.add(0, u)
                            persist()
                        }
                    }) { Text("保存") }
                }
                if (saved.isNotEmpty()) {
                    SectionTitle("保存した URL")
                    saved.toList().forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                AppRow(title = s, subtitle = "") { openUrl(s) }
                            }
                            TextButton(onClick = {
                                saved.remove(s)
                                persist()
                            }) { Text("削除") }
                        }
                    }
                }
            }

            HorizontalDivider()
            TextButton(onClick = onOpenNotices) { Text("お知らせ・ライセンス") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 見出し */
@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

/** 押せる行 */
@Composable
internal fun AppRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (subtitle.isNotEmpty()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}
