package glass.sabase.platform

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.jigglass.ble.BleCompanionDeviceService
import app.jigglass.ble.BleDeviceSelector
import app.jigglass.glass.GlassesSDK
import app.jigglass.glass.SdkActivityHost
import app.jigglass.glass.SdkDevicePersistence
import app.jigglass.glass.getGlassManager
import glass.sabase.glass.GlassConnection
import glass.sabase.glass.GlassPermission
import glass.sabase.plugin.PluginPermission
import glass.sabase.runtime.SabaseExtension
import glass.sabase.runtime.SabaseHost
import glass.sabase.runtime.SabaseOptions
import glass.sabase.runtime.SabaseRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Android で sabase を使う入口。アプリは自分の Application と Activity から呼ぶ。
 *
 * ```
 * class MyApp : Application() {
 *     override fun onCreate() { super.onCreate(); SabaseAndroid.start(this, extensions, SabaseOptions(webDebugging = BuildConfig.DEBUG)) }
 * }
 * class MainActivity : ComponentActivity() {
 *     override fun onCreate(b: Bundle?) { super.onCreate(b); SabaseAndroid.attach(this); setContent { ... } }
 *     override fun onActivityResult(req: Int, res: Int, data: Intent?) {
 *         if (!SabaseAndroid.onActivityResult(req, res, data)) super.onActivityResult(req, res, data)
 *     }
 * }
 * ```
 * 権限・SDK のサービスなどはアプリのマニフェストで宣言する（README の「アプリが宣言するもの」）。
 */
object SabaseAndroid {
    private var current: WeakReference<ComponentActivity>? = null
    private var selector: BleDeviceSelector? = null
    private val keys = AtomicInteger(0)

    /** アプリの Context（[start] のあと）。拡張がアプリ専用の保存場所などを使うとき */
    fun context(): Context = appContextOrThrow()

    /** SDK の初期化と sabase の開始（Application.onCreate で1回） */
    fun start(application: Application, extensions: List<SabaseExtension> = emptyList(), options: SabaseOptions = SabaseOptions()): SabaseHost {
        appContext = application.applicationContext
        if (options.webDebugging) GlassesSDK.setLogger { tag, msg -> Log.d(tag, msg) }
        // 画面の取得を使うアプリだけ、SDK を開発向けにして接続のときにログを購読する（SDK の captureScreenshot の決まり）
        GlassesSDK.setProd(!options.screenCapture)
        GlassesSDK.setSubscribeDeviceLogOnConnect(options.screenCapture)
        GlassesSDK.setDevicePersistence(SharedPrefsDevicePersistence(application))
        SdkActivityHost.showBleDeviceSelectionDialog = null
        return SabaseRuntime.start(GlassConnection(getGlassManager(application.applicationContext)), extensions, options)
    }

    /**
     * 前面に出る Activity をつなぐ（onCreate で）。グラスの選択ダイアログの用意と、
     * （Bluetooth の許可があれば）前回のグラスへの自動接続を行い、プラグインのための OS の許可もこの Activity から求める。
     * Activity が閉じると自動で外れる。
     */
    fun attach(activity: ComponentActivity) {
        check(appContext != null) { "SabaseAndroid.start を先に呼ぶ" }
        current = WeakReference(activity)
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val s = BleDeviceSelector(activity)
        selector = s
        SdkActivityHost.showBleDeviceSelectionDialog = { _: Context, callback: (String?) -> Unit ->
            s.showDialog(scope = scope, singleTarget = false, callback = callback)
        }
        // 起動時には許可を求めない（求めるのはつなぐ操作のとき。GlassConnection）
        if (blePermissionGranted()) BleCompanionDeviceService.connectToLastDevice(activity)
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                current = WeakReference(activity)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                if (current?.get() === activity) {
                    current = null
                    selector = null
                    SdkActivityHost.showBleDeviceSelectionDialog = null
                }
                scope.cancel()
            }
        })
    }

    private val BLE = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

    internal fun blePermissionGranted(): Boolean {
        val ctx = appContext ?: return false
        return BLE.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    }

    /** Bluetooth の許可を求める。前面の Activity が無ければ DENIED */
    internal suspend fun requestBlePermission(): GlassPermission {
        if (blePermissionGranted()) return GlassPermission.GRANTED
        val activity = current?.get() ?: return GlassPermission.DENIED
        val result = suspendCancellableCoroutine { cont ->
            request(activity, BLE) { if (cont.isActive) cont.resume(it) }
        }
        if (result.isNotEmpty() && result.values.all { it }) return GlassPermission.GRANTED
        // 断られたあと OS が理由の説明を求めない＝もう聞かない（「今後表示しない」など）
        val blocked = BLE.any {
            ContextCompat.checkSelfPermission(activity, it) != PackageManager.PERMISSION_GRANTED &&
                !activity.shouldShowRequestPermissionRationale(it)
        }
        return if (blocked) GlassPermission.BLOCKED else GlassPermission.DENIED
    }

    /** このアプリの OS の設定画面を開く */
    internal fun openAppSettings() {
        val ctx = current?.get() ?: appContext ?: return
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
        if (ctx !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    /** Activity の onActivityResult から呼ぶ（グラスの選択の結果）。sabase が受け取ったら true */
    @Suppress("DEPRECATION")
    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean =
        selector?.onActivityResult(requestCode, resultCode, data, MainScope()) == true

    /** OS の許可を求める（アプリがプラグインに使わせると答えたあと）。前面の Activity が無ければ false */
    internal fun requestOsPermissions(kinds: List<PluginPermission>, done: (Boolean) -> Unit) {
        val perms = kinds.flatMap {
            when (it) {
                PluginPermission.MICROPHONE -> listOf(Manifest.permission.RECORD_AUDIO)
                PluginPermission.CAMERA -> listOf(Manifest.permission.CAMERA)
                PluginPermission.LOCATION -> listOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }.toTypedArray()
        val ctx = appContext
        if (ctx != null && perms.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            done(true)
            return
        }
        val activity = current?.get()
        if (activity == null) {
            done(false)
            return
        }
        request(activity, perms) { granted -> done(granted.isNotEmpty() && granted.values.all { it }) }
    }

    private fun request(activity: ComponentActivity, perms: Array<String>, done: (Map<String, Boolean>) -> Unit) {
        val key = "sabase-permission-${keys.incrementAndGet()}"
        var launcher: androidx.activity.result.ActivityResultLauncher<Array<String>>? = null
        launcher = activity.activityResultRegistry.register(key, ActivityResultContracts.RequestMultiplePermissions()) { result ->
            launcher?.unregister()
            done(result)
        }
        launcher.launch(perms)
    }
}

/** 前回接続したグラスの ID をアプリごとに保存する */
class SharedPrefsDevicePersistence(context: Context) : SdkDevicePersistence {
    private val prefs = context.applicationContext.getSharedPreferences("sabase_glass", Context.MODE_PRIVATE)

    override var lastDeviceId: String?
        get() = prefs.getString("last_device_id", null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove("last_device_id") else putString("last_device_id", value)
            }.apply()
        }
}
