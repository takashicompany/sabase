package glass.sabase.launcher

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import glass.sabase.runtime.RunningPlugin
import glass.sabase.runtime.SabaseConfig
import glass.sabase.runtime.SabaseHost

/** ランチャーの画面 */
internal sealed interface LauncherScreen {
    data object Home : LauncherScreen

    data object Notices : LauncherScreen

    data class Plugin(val plugin: RunningPlugin) : LauncherScreen
}

/**
 * 見本のランチャー（ホーム → プラグイン / お知らせ）。画面は sabase ではなくこのランチャーが持つ。
 * プラグインがマイク・カメラ・位置を求めたら、利用者に確かめる（[PermissionDialog]）。
 */
@Composable
fun LauncherApp(config: SabaseConfig, host: SabaseHost) {
    val stack = remember { mutableStateListOf<LauncherScreen>(LauncherScreen.Home) }

    fun open(plugin: RunningPlugin) {
        // プラグインの上にプラグインは重ねない（入れ替える）
        if (stack.last() is LauncherScreen.Plugin) stack.removeAt(stack.lastIndex)
        stack.add(LauncherScreen.Plugin(plugin))
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    val permissions = remember { PermissionAsker() }
    DisposableEffect(host) {
        host.permissionHandler = permissions
        onDispose { if (host.permissionHandler === permissions) host.permissionHandler = null }
    }
    MaterialTheme {
        PermissionDialog(permissions)
        BackHandler(enabled = stack.size > 1 && stack.last() !is LauncherScreen.Plugin) { back() }
        when (val s = stack.last()) {
            LauncherScreen.Home -> HomeScreen(
                config = config,
                host = host,
                onOpen = { open(it) },
                onOpenNotices = { stack.add(LauncherScreen.Notices) },
            )
            LauncherScreen.Notices -> NoticesScreen(onBack = { back() })
            is LauncherScreen.Plugin -> key(s) {
                PluginScreen(plugin = s.plugin, host = host, onClose = { back() })
            }
        }
    }
}

/** OS の「戻る」操作（Android の戻るボタン）。iOS では何もしない */
@Composable
internal expect fun BackHandler(enabled: Boolean, onBack: () -> Unit)
