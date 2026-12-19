import Foundation
import SwiftUI
import UIKit
import SaberaAppSDK
import SaberaIOSBridge

/// sabase の iOS 側の入口。アプリの App の init で `Sabase.setUp()` を呼ぶ。
/// sabase は画面を持たない。画面はアプリが作る（Compose の画面なら ComposeUIViewController で包んで置く）。
@MainActor
enum Sabase {
    /// SDK の初期化（公式サンプルと同じ）と sabase の開始。App の init で1回呼ぶ
    /// - extensions: sabase に足す拡張（無ければ空）
    /// - webDebugging: プラグインの WebView を Safari の Web インスペクタで調べられるようにするか。開発用のビルドだけ true にする
    /// - screenCapture: グラスの画面の取得（sabera.captureScreenshot）を使うか。true なら SDK を開発向けにし、接続のときにログを購読する
    ///   （SDK の決まり。ログの購読中はグラスが深いスリープに入らない。開発ファームウェアも要る）
    static func setUp(productImage: UIImage = UIImage(systemName: "eyeglasses")!, extensions: [SabaseExtension] = [], webDebugging: Bool = false, screenCapture: Bool = false) {
        #if DEBUG
        GlassesSDK.shared.setLogger { tag, msg in
            print("[\(tag)] \(msg)")
        }
        GlassesSDK.shared.setProd(isProd: false)
        #else
        GlassesSDK.shared.setProd(isProd: true)
        #endif
        if screenCapture {
            GlassesSDK.shared.setProd(isProd: false)
        }
        GlassesSDK.shared.setSubscribeDeviceLogOnConnect(enabled: screenCapture)
        GlassesSDK.shared.setDevicePersistence(persistence: SabaseDevicePersistence())
        SaberaIOS.initialize(productImage: productImage)
        _ = SabaseIosKt.startSabase(extensions: extensions, webDebugging: webDebugging, screenCapture: screenCapture)
    }

    /// アプリが前面に来たときに呼ぶ（scenePhase が .active になったとき）
    static func onAppActivated() {
        SaberaIOS.onAppActivated()
    }
}

/// 前回接続したグラスの ID を保存する
final class SabaseDevicePersistence: SdkDevicePersistence {
    private let key = "sabase.last_device_id"

    var lastDeviceId: String? {
        get { UserDefaults.standard.string(forKey: key) }
        set {
            if let v = newValue {
                UserDefaults.standard.set(v, forKey: key)
            } else {
                UserDefaults.standard.removeObject(forKey: key)
            }
        }
    }
}
