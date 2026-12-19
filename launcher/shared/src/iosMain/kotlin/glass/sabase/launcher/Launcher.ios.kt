package glass.sabase.launcher

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.ComposeUIViewController
import glass.sabase.runtime.SabaseRuntime
import glass.sabase.runtime.loadSabaseConfig
import platform.UIKit.UIViewController

@Composable
internal actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

/**
 * ランチャーの画面（iOS）。Swift から `Launcher_iosKt.LauncherViewController()` で作る。
 * sabase の開始（Sabase.setUp）のあとに呼ぶ。設定はバンドルの sabase/app.json。
 */
fun LauncherViewController(): UIViewController {
    val config = loadSabaseConfig()
    val host = SabaseRuntime.host
    return ComposeUIViewController { LauncherApp(config, host) }
}
