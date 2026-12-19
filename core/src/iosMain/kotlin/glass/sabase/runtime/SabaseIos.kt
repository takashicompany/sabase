package glass.sabase.runtime

import app.jigglass.glass.getGlassManager
import glass.sabase.glass.GlassConnection
import glass.sabase.platform.IosPlatformContext

/**
 * iOS で sabase を始める（Swift の Sabase.setUp が呼ぶ。SDK の初期化のあと）。
 * extensions: アプリが使う拡張。webDebugging: プラグインの WebView を Web インスペクタで調べられるようにするか（開発用のビルドだけ true）
 * screenCapture: グラスの画面の取得を使うか（SabaseOptions.screenCapture。SDK の設定は Swift の Sabase.setUp が先に済ませる）
 */
fun startSabase(extensions: List<SabaseExtension>, webDebugging: Boolean): SabaseHost =
    startSabase(extensions, webDebugging, screenCapture = false)

fun startSabase(extensions: List<SabaseExtension>, webDebugging: Boolean, screenCapture: Boolean): SabaseHost =
    SabaseRuntime.start(
        GlassConnection(getGlassManager(IosPlatformContext)),
        extensions,
        SabaseOptions(webDebugging = webDebugging, screenCapture = screenCapture),
    )
