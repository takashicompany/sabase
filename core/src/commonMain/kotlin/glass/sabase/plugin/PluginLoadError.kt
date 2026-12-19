package glass.sabase.plugin

/**
 * プラグインのページ（いちばん上の枠の、ページそのもの）が読み込めなかったこと。
 * 画像などページの中の部品の失敗は含まない。理由を画面に出すかどうか・どう出すかはアプリが決める。
 *
 * @param kind NETWORK: つながらない（オフライン・名前が引けない・時間切れなど）、SSL: 証明書のエラー、
 *   HTTP: サーバーが 400 以上を返した（[code] にその番号）
 * @param code NETWORK は WebView のエラーの番号、HTTP は状態の番号、SSL は 0
 * @param description WebView・OS が返した説明（英語のことがある）
 */
class PluginLoadError(val kind: Kind, val url: String, val code: Int, val description: String) {
    enum class Kind { NETWORK, SSL, HTTP }

    override fun toString(): String = "PluginLoadError($kind, $code, $description, $url)"
}
