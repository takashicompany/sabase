package glass.sabase.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import glass.sabase.notice.Notices

/** お知らせ・ライセンス（SDK 利用規約が求める libopus の表記を含む） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoticesScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("お知らせ・ライセンス") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← 戻る") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 文言は sabase が持つ（アプリが必ず見せるもの）
            Notices.sections.forEach { s ->
                Heading(s.title)
                if (s.monospace) Text(s.body, fontFamily = FontFamily.Monospace, fontSize = 11.sp) else Text(s.body)
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)
