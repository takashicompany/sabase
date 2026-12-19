import SwiftUI
import SaberaAppSDK

/// sabase を使うアプリ（iOS）の見本。sabase の初期化と、ランチャーの画面（launcher-shared）を置くだけ
@main
struct LauncherApp: App {
    @Environment(\.scenePhase) private var scenePhase

    init() {
        #if DEBUG
        Sabase.setUp(webDebugging: true)
        #else
        Sabase.setUp()
        #endif
    }

    var body: some Scene {
        WindowGroup {
            LauncherRootView().ignoresSafeArea()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Sabase.onAppActivated() }
        }
    }
}

/// ランチャーの画面
struct LauncherRootView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        #if DEBUG
        // 確認用（デバッグビルドだけ）: 起動引数 -sabaseSelfCheck で、プラグインの隔離と許可の確認を本物の WebView で行う
        if ProcessInfo.processInfo.arguments.contains("-sabaseSelfCheck") {
            return SelfCheck_iosKt.SelfCheckViewController()
        }
        #endif
        return Launcher_iosKt.LauncherViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
