package glass.sabase.runtime

/**
 * sabase の拡張。アプリが起動時に sabase へ渡す（Android は SabaseAndroid.start(extensions = ...)、
 * iOS は Sabase.setUp(extensions:)）。
 *
 * 拡張は画面を持たない（スマホの画面を持つのはアプリだけ）。拡張ができるのは次のこと:
 * - アプリが動いているあいだ続く仕事をする（host.scope）
 * - グラスを使う（host.glasses。プラグインが動いていないとき）
 * - 端末にプラグインを保存する（host.store）
 * - 画面に出さずにプラグインを動かす（glass.sabase.plugin.OffscreenPlugin）
 * - 拡張ごとのデータの置き場を使う（host.extensionDataDir）
 * 状態や操作は拡張が自分の API として公開し、画面はアプリが作る。
 */
abstract class SabaseExtension {
    /** 拡張ごとに違う名前（英数字・-・_）。保存場所の名前にも使う */
    abstract val id: String

    /** 拡張の名前（グラスの通知などに使う） */
    abstract val title: String

    /** sabase が動き始めたときに1回呼ばれる（メインスレッド） */
    open fun onStart(host: SabaseHost) {}
}
