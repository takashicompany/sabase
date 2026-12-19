package glass.sabase.launcher

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import glass.sabase.platform.SabaseAndroid
import glass.sabase.runtime.SabaseOptions
import glass.sabase.runtime.SabaseRuntime
import glass.sabase.runtime.loadSabaseConfig

/** sabase を始める（拡張は使わない） */
class LauncherApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SabaseAndroid.start(this, extensions = emptyList(), options = SabaseOptions(webDebugging = BuildConfig.DEBUG))
    }
}

/** ランチャーの画面（設定は app.json） */
class LauncherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        SabaseAndroid.attach(this)
        val config = loadSabaseConfig()
        setContent { LauncherApp(config, SabaseRuntime.host) }
    }

    @Deprecated("Use Activity Result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (SabaseAndroid.onActivityResult(requestCode, resultCode, data)) return
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }
}
