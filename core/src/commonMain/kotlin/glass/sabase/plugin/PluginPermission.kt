package glass.sabase.plugin

import glass.sabase.runtime.RunningPlugin

/** プラグインがスマホに求める許可の種類 */
enum class PluginPermission { MICROPHONE, CAMERA, LOCATION }

/**
 * プラグインが許可を求めたときに、使わせてよいかをアプリが答える口（SabaseHost.permissionHandler）。
 * アプリは利用者に「どのプラグインが何を求めているか」を見せて確かめ、answer(true/false) を1回呼ぶ。
 * true のときだけ sabase が OS の許可を求めて（まだ無ければ）使わせる。答えなければ使わせない。
 * メインスレッドで呼ばれる。answer もメインスレッドで呼ぶ。
 */
fun interface PluginPermissionHandler {
    fun request(plugin: RunningPlugin, permission: PluginPermission, answer: (Boolean) -> Unit)
}
