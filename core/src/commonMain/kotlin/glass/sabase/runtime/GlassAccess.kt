package glass.sabase.runtime

import glass.sabase.bridge.GlassCommands
import glass.sabase.bridge.GlassEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn

/**
 * グラスとのつながりの今の様子。
 * @param commands 接続中のグラスへの命令の口（未接続なら null。一時停止中でも入っている）
 */
data class GlassLinkStatus(val commands: GlassCommands?, val connected: Boolean, val paused: Boolean) {
    /** 命令を送れるときだけの口（接続中で一時停止していない） */
    val usable: GlassCommands? get() = commands.takeIf { connected && !paused }
}

/** グラスとのつながり（本番は GlassConnection から作る ConnectionLink。テストや試しには自前のものを渡せる） */
interface GlassLink {
    val status: StateFlow<GlassLinkStatus>
}

/** 今グラスを使っているもの */
sealed interface GlassOwner {
    data object None : GlassOwner

    /** プラグインが動いている（プラグインが最優先） */
    data object Plugin : GlassOwner

    data class Extension(val id: String) : GlassOwner
}

/** プラグイン（動かすときに渡すもの・動いているもの）。storedId は端末に保存したプラグインのとき */
data class RunningPlugin(val title: String, val url: String, val storedId: String?)

/**
 * 拡張やアプリがプラグインの外からグラスを使うための口。
 *
 * 決まり（ぶつからないように）:
 * - プラグインが動いているあいだはプラグインがグラスを使う。拡張の [commands] は null、[events] は流れない
 * - 拡張は [claim] で使う宣言をする。最後に宣言した拡張が使う。[release] で手放す
 * - プラグインが止まると、宣言している拡張に戻る（[owner] で分かるので、戻ったら表示し直す）
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GlassAccess(internal val link: GlassLink, scope: CoroutineScope) {
    private val usable: StateFlow<GlassCommands?> =
        link.status.map { it.usable }.stateIn(scope, SharingStarted.Eagerly, link.status.value.usable)

    private val claimant = MutableStateFlow<String?>(null)
    private val _running = MutableStateFlow<RunningPlugin?>(null)

    /** 動いているプラグイン（無ければ null） */
    val runningPlugin: StateFlow<RunningPlugin?> = _running.asStateFlow()

    /** 命令を送れるか（接続中で一時停止していない） */
    val connected: StateFlow<Boolean> =
        usable.map { it != null }.stateIn(scope, SharingStarted.Eagerly, usable.value != null)

    val owner: StateFlow<GlassOwner> = combine(claimant, _running) { c, r -> ownerOf(c, r) }
        .stateIn(scope, SharingStarted.Eagerly, ownerOf(claimant.value, _running.value))

    private val allEvents = usable
        .flatMapLatest { it?.events ?: emptyFlow() }
        .shareIn(scope, SharingStarted.WhileSubscribed())

    private fun ownerOf(c: String?, r: RunningPlugin?): GlassOwner = when {
        r != null -> GlassOwner.Plugin
        c != null -> GlassOwner.Extension(c)
        else -> GlassOwner.None
    }

    /** extensionId は使う側の名前（拡張の id。アプリが使うならアプリが決めた名前） */
    fun claim(extensionId: String) {
        claimant.value = extensionId
    }

    fun release(extensionId: String) {
        if (claimant.value == extensionId) claimant.value = null
    }

    fun isOwner(extensionId: String): Boolean = owner.value == GlassOwner.Extension(extensionId)

    /** この拡張がグラスを使えるときだけ命令の口を返す */
    fun commands(extensionId: String): GlassCommands? = if (isOwner(extensionId)) usable.value else null

    /** この拡張がグラスを使っているあいだのグラスからの入力（gesture / mic / imu / battery など） */
    fun events(extensionId: String): Flow<GlassEvent> = allEvents.filter { isOwner(extensionId) }

    /** プラグインが動き始めた・止まった（sabase の PluginWebView が呼ぶ） */
    internal fun pluginStarted(plugin: RunningPlugin) {
        _running.value = plugin
    }

    internal fun pluginStopped(plugin: RunningPlugin) {
        if (_running.value == plugin) _running.value = null
    }
}
