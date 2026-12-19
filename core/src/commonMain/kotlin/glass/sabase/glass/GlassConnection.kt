package glass.sabase.glass

import app.jigglass.glass.GlassClient
import app.jigglass.glass.GlassManager
import app.jigglass.glass.PlatformContext
import glass.sabase.bridge.GlassCommands
import glass.sabase.bridge.SdkGlassCommands
import glass.sabase.platform.glassPermissionGranted
import glass.sabase.platform.openAppSettings
import glass.sabase.platform.requestGlassPermission
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** グラスとの接続の状態 */
sealed interface GlassState {
    data object Disconnected : GlassState

    data object Connecting : GlassState

    /** name はグラスの名前（無ければ ID） */
    data class Connected(val name: String) : GlassState

    /** 一時停止中（別のアプリに譲っている） */
    data object Paused : GlassState
}

/** グラスとつなぐための OS の許可（Android は近くのデバイス、iOS は Bluetooth） */
enum class GlassPermission {
    GRANTED,

    /** 断られた。もう一度求めると OS が聞き直す */
    DENIED,

    /** 断られていて OS がもう聞かない（「今後表示しない」や iOS の設定でオフ）。OS の設定で許可してもらう */
    BLOCKED,
}

/** 許可が無くてつなげなかった。message は利用者向けの説明 */
class GlassPermissionException(val permission: GlassPermission) : Exception(
    when (permission) {
        GlassPermission.BLOCKED ->
            "グラスとつなぐための Bluetooth（近くのデバイス）の許可がオフになっています。設定でこのアプリに許可してください"
        else -> "グラスとつなぐには Bluetooth（近くのデバイス）の許可が必要です。もう一度押すと許可を求めます"
    },
)

/**
 * グラスとの接続をまとめる（公式サンプルと同じ流れ）。画面は持たない。状態は [state]、操作は下の関数。
 * - 選んでつなぐ: [selectAndConnect]（SDK が OS のデバイス選択を出し、選ばれたグラスを返す）
 * - 前回のグラスにつなぐ: [reconnectLast]
 * - 切断（前回の記録も消える）: [disconnect]
 * - 一時停止（別のアプリに譲る）/ 再開: [pause] / [resume]（SDK 1.2.1 から）
 * - OS の許可: つなぐ操作（[selectAndConnect] / [reconnectLast]）のときに求める（起動時には求めない）。
 *   断られたら [GlassPermissionException] を投げる。もう聞かれない状態なら [openSettings] で OS の設定を開ける
 */
class GlassConnection(val manager: GlassManager) {
    val client: StateFlow<GlassClient?> get() = manager.connectedDevice
    val isConnecting: StateFlow<Boolean> get() = manager.isConnecting
    val isPaused: StateFlow<Boolean> get() = manager.isConnectionPaused
    val hasLastDevice: Boolean get() = manager.hasLastConnectedDevice

    /** 今の状態 */
    fun currentState(): GlassState = stateOf(client.value, isConnecting.value, isPaused.value)

    /** 状態の移り変わり（最初に今の状態が流れる） */
    val state: Flow<GlassState>
        get() = combine(client, isConnecting, isPaused) { c, connecting, paused -> stateOf(c, connecting, paused) }
            .distinctUntilChanged()

    private fun stateOf(c: GlassClient?, connecting: Boolean, paused: Boolean): GlassState = when {
        paused -> GlassState.Paused
        c != null -> GlassState.Connected(c.deviceName ?: c.deviceIdentifier)
        connecting -> GlassState.Connecting
        else -> GlassState.Disconnected
    }

    private var cached: Pair<GlassClient, GlassCommands>? = null

    /** 接続中のグラスへの命令。同じクライアントには同じものを返す */
    fun commandsFor(client: GlassClient): GlassCommands {
        cached?.let { (c, cmds) -> if (c === client) return cmds }
        return SdkGlassCommands(client.createCommandManager(), client).also { cached = client to it }
    }

    /** 許可があるか（求めはしない） */
    val permissionGranted: Boolean get() = glassPermissionGranted()

    /** 許可を求める（もう許可されていれば何も出さずに GRANTED） */
    suspend fun requestPermission(): GlassPermission = requestGlassPermission()

    /** このアプリの OS の設定画面を開く（許可を変えてもらうため） */
    fun openSettings() = openAppSettings()

    private suspend fun requirePermission() {
        val p = requestGlassPermission()
        if (p != GlassPermission.GRANTED) throw GlassPermissionException(p)
    }

    /** 許可を求めてから、OS の選択画面でグラスを選んでつなぐ。許可が無ければ [GlassPermissionException] */
    suspend fun selectAndConnect(context: PlatformContext): GlassClient? {
        requirePermission()
        return manager.showAutomaticSelectionDialog(context)
    }

    /** 前回のグラスにつなぐ。記録がなければ false。許可が無ければ [GlassPermissionException] */
    suspend fun reconnectLast(): Boolean {
        requirePermission()
        val last = manager.lastConnectedDevice ?: return false
        manager.connect(last)
        return true
    }

    suspend fun disconnect() {
        client.value?.let { manager.disconnect(it) }
    }

    suspend fun pause(): Boolean {
        val c = client.value ?: return false
        return manager.pauseConnection(c)
    }

    suspend fun resume(): Boolean = manager.resumeConnection()
}
