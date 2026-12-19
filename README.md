# sabase

SABERA グラス向けのスマホアプリの中で、WebView を通してプラグインと SABERA の機能をつなぐ部分。Android と iOS の両方で動く。

## 決まり: スマホの画面を持つのはアプリだけ

**スマホの画面を持つのはアプリだけ。sabase と sabase-plugin-maker は画面を持たない。**

sabase は機能（状態を流す API と、操作を受ける API）だけを持つ。一覧・接続の操作・お知らせ・プラグインを動かす画面などは、
それぞれのアプリが自分で作る。sabase が用意するのは、画面に置くための「プラグインを動かす WebView」だけ（枠・見出し・戻るボタンは無い）。
グラスの表示（グラスに何を出すか）も、プラグインが動いていないときはアプリが決める。

## ことば

| ことば | 意味 |
|---|---|
| アプリ | スマホのアプリ（Android / iOS）。スマホの画面を持つのはアプリだけ |
| sabase | アプリの中で、WebView を通してプラグインと SABERA の機能をつなぐ部分（このリポジトリ）。画面は持たない |
| sabase-plugin-maker | sabase の拡張。プラグインを作るための機能（Claude・プロジェクト・声）。画面は持たない（別のリポジトリ） |
| プラグイン | WebView の中で動くプログラム（HTML + JavaScript）。`sabera.js` を読み込んでグラスを操作する |

## 分担

| 持ち主 | 持つもの |
|---|---|
| アプリ | スマホの画面すべて（グラスの接続、プラグインの一覧、プラグインを動かす画面、お知らせ・ライセンス、許可の確認など）。プラグインが動いていないときのグラスの表示。権限・通信の設定（マニフェスト / Info.plist）。2回タップなど、プラグインに届ける前のグラスの入力をどう扱うか |
| sabase | プラグインを動かす WebView（部品）、sabase とプラグインのやりとり（`sabera.js`）、グラスの接続・切断・一時停止の API と状態、プラグインごとの出どころ（隔離）、許可の問い合わせの口、端末へのプラグインの保存、画面に出さずにプラグインを動かす口、グラスを使う順番（プラグイン優先）、小さな値の保存、同梱プラグインの一覧（app.json）、アプリが必ず見せる文言（安全の注意・ライセンス） |
| sabase-plugin-maker | sabase の拡張。sabase の上で、Claude とのやりとり、プロジェクトと版、試運転、声の聞き取り、キーの保存などの機能を API として持つ |

## sabase ができること

- グラスとの接続（`GlassConnection`）: 状態（未接続・接続中・つながっている・一時停止中）を流し、選んで接続・前回のグラスに接続・切断・一時停止（他のアプリに譲る）・再開を受け付ける。
  グラスを選ぶ画面は SDK が出す OS の選択画面
- プラグインを動かす WebView（`PluginWebView`）: アプリの Compose の画面の好きな場所に置く。`sabera.js` の命令をグラスへ届け、グラスの入力（タップ・頭の向き・マイク・電池など）をプラグインへ届ける。
  外すと、プラグインが変えたグラスの状態を戻す（IMU とマイクの送信を止める、開いたマイクを閉じる、アニメーション・キャンバス・分割レイアウトを閉じる、画面をホームに戻す。ホーム画面の配置は利用者の設定として残す）
- プラグインごとの出どころ（`PluginOrigins`）: 同梱・端末に保存・画面に出さない実行の、どのプラグインも別の出どころで動く。下の「プラグインの隔離」
- 許可の問い合わせ（`SabaseHost.permissionHandler`）: プラグインがマイク・カメラ・位置を求めたら、どのプラグインが何を求めたかをアプリに尋ねる。下の「許可」
- 端末へのプラグインの保存（`host.store`）: 保存・一覧・読み出し・削除。保存の途中でアプリが落ちても、前の版か新しい版のどちらかが残る
- 画面に出さずにプラグインを動かす（`OffscreenPlugin`）: 任意のグラスの実装（命令の受け手）につないで動かす。保存データは使い捨て
- グラスを使う順番（`host.glasses`）: プラグインが動いているあいだはプラグインが使う。そうでないときは、使うと宣言した拡張やアプリが使う
- 同梱プラグインの一覧（`loadSabaseConfig()`、app.json）
- アプリが必ず見せる文言（`Notices`）: 安全の注意、SDK の表記、libopus の表記（SDK 利用規約が求めるもの）
- 小さな値の保存（`KeyValueStore`）
- グラスの画面の取得（プラグインの `sabera.captureScreenshot()`。SDK 1.3.1）: グラスの表示 640×480 を 1 枚取り、プラグインへ返す。
  取れたときは `host.screenshotListener` でアプリにも元のデータのまま知らせる（保存するかはアプリが決める）。下の「グラスの画面の取得」

プラグインは Android と iOS で同じものがそのまま動く。ブラウザのシミュレーター（隣の `simulator/`）で作ったプラグインもそのまま動く。

## フォルダ

| パス | 中身 |
|---|---|
| `core/` | sabase 本体（Kotlin Multiplatform のライブラリ。Gradle では `:sabase`）。画面は無い |
| `sdk/sabera.js` | プラグインが読み込む JS API |
| `plugins/` | 見本のプラグイン（showcase / dodge / mic-meter） |
| `app.json` | ランチャーの設定（名前と同梱プラグインの一覧） |
| `launcher/` | sabase を確かめるための見本のアプリ「sabase launcher」の Android 部分 |
| `launcher/shared/` | ランチャーの画面（Android と iOS で共通の Compose。Gradle では `:launcher-shared`）。iOS の framework もここで作る |
| `iosApp/` | ランチャーの iOS 部分（Xcode プロジェクト） |
| `ios/` | iOS で共通に使う Swift（SDK の初期化と sabase の開始）と、プラグインをアプリに入れるスクリプト |
| `SwiftPM/` | iOS 用の SDK 部品（Swift ブリッジと Opus） |
| `scripts/` | シミュレーターからの見本のプラグインの取り込み |

## 見本のアプリ（sabase launcher）

sabase を確かめるためのアプリ。画面（同梱プラグインの一覧・URL を入れて開く・接続・お知らせ・許可の確認）はランチャーが持つ。
URL を入れて任意のページを開く機能は、確認用のランチャーだけのもの。

準備:

- JDK 17 以上（21 で確認）、Android SDK（compileSdk 37）、Xcode 26 系
- `local.properties` に Android SDK の場所を書く（例: `sdk.dir=/path/to/android-sdk`）
- SDK は https://sdk.sabera.glass/maven から認証なしで取得される

### Android

```bash
./gradlew :launcher:assembleDebug     # APK を作る（launcher/build/outputs/apk/debug/）
./gradlew :launcher:installDebug      # つないだ端末に入れる
```

- グラスとの接続は Bluetooth を使うので実機が必要（エミュレーターでは画面とプラグインの確認だけできる）
- 起動時には Bluetooth の権限を求めない。「グラスを選んで接続」を押したときに求め、断られたら理由を出す（もう聞かれない状態なら「設定を開く」を出す）

### iOS

```bash
xcodebuild -project iosApp/Launcher.xcodeproj -scheme Launcher \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath build/ios CODE_SIGNING_ALLOWED=NO build
```

- 初回は SDK の取得と Kotlin のビルドで数分かかる
- 実機に入れるときは Xcode で `iosApp/Launcher.xcodeproj` を開き、Signing の Team を自分のものにして Run する。
  バンドル ID（`glass.sabase.launcher`）が他と重なる場合は変える
- iOS 18.2 以上
- デバッグビルドだけ、起動引数 `-sabaseSelfCheck` で隔離と許可の確認を本物の WebView で行い、結果をコンソールに出す
  （`xcrun simctl launch --console-pty <端末> glass.sabase.launcher -sabaseSelfCheck`。`[selfcheck] DONE pass=<n> fail=<n>` が最後に出る）

| ホーム（Android） | プラグイン（Android） | ホーム（iOS） |
|---|---|---|
| ![](screenshots/android-home.png) | ![](screenshots/android-showcase.png) | ![](screenshots/ios-home.png) |

| プラグインがマイクを求めた（ランチャーの確認） | 「許可しない」のあと（プラグインには NotAllowedError） |
|---|---|
| ![](screenshots/android-permission.png) | ![](screenshots/android-permission-denied.png) |

### ランチャーでプラグインを開く

| 開き方 | 方法 |
|---|---|
| 同梱 | 「同梱のプラグイン」から選ぶ |
| URL | 「URL を開く」に URL を入れて「開く」。「保存」で一覧に残る |
| 開発サーバー（Android） | PC で開発サーバーを localhost で動かし、`adb reverse tcp:5173 tcp:5173` のあと `http://localhost:5173/` を開く |
| 開発サーバー（iOS シミュレーター） | Mac の `http://localhost:5173/` をそのまま開ける |

デバッグ（開発用のビルドだけ。アプリが `webDebugging` を指定したとき）:

- Android: PC の Chrome で chrome://inspect を開くと WebView の中を調べられる
- iOS: Mac の Safari の「開発」メニューからアプリの WebView を調べられる

読み込みの失敗: `PluginWebView(onLoadError = { e -> ... })` で、プラグインのページ（いちばん上の枠）が読み込めなかったこと
（`PluginLoadError` の `kind`: NETWORK = つながらない、SSL = 証明書のエラー、HTTP = 400 以上）を受け取れる。
理由の出し方ともう一度開く（`PluginWebView` を作り直す）はアプリが決める

グラスへの命令を写す（開発用のビルドだけ。Android）: `SabaseOptions(wrapGlassLink = { link, scope -> ... })` で、
sabase が使うグラスとのつながりをアプリが包める。プラグインとアプリが送るグラスへの命令はすべてここを通るので、
包んだ側で命令を PC に写すなどができる。リリース版では渡さない

## プラグインの書き方

```html
<script src="../../sdk/sabera.js"></script>
<script>
  sabera.ready().then((state) => {
    sabera.enterEmptyScreenPage();
    sabera.sendEmptyScreenContent('こんにちは');
  });
  sabera.on('gesture', (e) => console.log(e.type));
</script>
```

- API は `sdk/sabera.js` と `simulator/README.md` を参照。関数名は SABERA SDK の `CommandManager` と同じ
- アプリに同梱するプラグインは `plugins/<名前>/` に置き、一覧を `app.json` に書く
- プラグインのフォルダ直下の HTML からは `../../sdk/sabera.js`（または `/sdk/sabera.js`）で sabera.js を読める（シミュレーターの `examples/` と同じ書き方）
- 命令の返事が 30 秒来なければ、その命令は `Error('timeout: <命令の名前>')` で失敗する

```json
{
  "appName": "アプリの名前",
  "allowUrlInput": true,
  "plugins": [
    { "title": "表示名", "path": "plugins/<名前>/index.html", "description": "説明" }
  ]
}
```

`allowUrlInput` は、URL を入れて開く機能を画面に出すかどうかをアプリが見るための値（ランチャーが使う）。

### プラグインの隔離

- プラグインはそれぞれ別の出どころで動く。Android は `https://sabase-<名前>.invalid/`、iOS は `sabase://<名前>/`。
  名前は種類と id から決まる（同梱は `b-`、端末に保存は `s-`、画面に出さない実行は `t-` で始まる）。同じプラグインはいつも同じ出どころ
- 保存データ（localStorage・IndexedDB・cookie など）は出どころごとに分かれ、他のプラグインからは読めない
- WebView は自分のプラグインのファイルだけを配る。他のプラグインのファイルは取れない（404）。同梱プラグインは、そのプラグインのフォルダの中だけが配られる
- どの出どころでも `/sdk/` の下には sabera.js が配られる
- sabase とのやりとりの口は、プラグインの出どころのいちばん上の枠だけにある。プラグインのページが外のサイトへ移ったら、グラスへの命令の口は渡さない。
  別の出どころの枠（iframe）からの命令も受けない
- 外への通信そのもの（天気を取るなど）は止めない。https のページから http を読む混在は許さない
- URL のプラグイン（`urlPlugin`）は、その URL の出どころで動く（保存データはその出どころのもの。sabase の出どころのプラグインのものは読めない）。
  `/sdk/` は sabase の出どころにしか配られないので、外のサイトのページは sabera.js を自分で置いて読み込む（例: ページと同じ場所に `sdk/sabera.js` をコピーして `<script src="sabera.js">`）。
  利用者が入れた URL を開くアプリは、sabase の出どころのホスト（`.invalid` で終わるもの）を断ること（そのプラグインのファイルと保存データに触れてしまう）
- 画面に出さずに動かすとき（`OffscreenPlugin`）は、使い捨ての出どころと保存場所で動かし、閉じると消す。本番のプラグインの保存データには触れない

### 許可

プラグインがスマホのマイク・カメラ・位置を求めたら、sabase は `SabaseHost.permissionHandler` に「どのプラグインが何を求めたか」を尋ねる。
アプリが利用者に確かめて「使わせる」と答えたときだけ、sabase が OS の許可を求め（まだ無ければ）、プラグインに使わせる。
アプリが答えなければ（`permissionHandler` が無い・「使わせない」）断る。アプリが OS の許可を持っているだけでは使わせない。

- iOS の位置は WKWebView に許可を受け取る口が無いので、ページの `navigator.geolocation` を包んで先にアプリに尋ねる。アプリが「使わせる」と答えたあと、WebKit と OS が自分の確認を出すことがある

### sabase とプラグインのやりとり

| 向き | Android | iOS |
|---|---|---|
| プラグイン → sabase | `window.SaberaNative.postMessage(json)` | `window.webkit.messageHandlers.sabera.postMessage(json)` |
| sabase → プラグイン | `window.SaberaNative` の `message` | `window.__saberaReceive(json)` |

```
プラグイン→sabase  { sabera: 1, kind: "hello" }
                   { sabera: 1, kind: "call", id, method, args }
sabase→プラグイン  { sabera: 1, kind: "result", id, ok, value?, error? }
                   { sabera: 1, kind: "event", event, data }
```

- `hello` を受けると `state`（接続・一時停止・電池・充電・host）を返す。`host` は `android` / `ios`
- `connected` は「命令がグラスに届くか」。`state` と `connection` イベントで同じ意味で、一時停止中は `connected: false, paused: true`
- 命令は受け付けた時点で `ok: true` を返す（グラスに届いたかは返さない。SDK と同じ）。
  `transferHomeLayoutImage` と `sendHomeLayoutAnimationFrame` だけはグラスに届いてから結果を `value` に入れて返す
- 未接続・一時停止中の命令は捨てる（`ok: true`。結果を待つ命令は `false` / `"BUSY"`）
- 知らない命令、引数の誤り（足りない・列挙の名前が違う・画像の長さが足りない）は `ok: false` と理由を返す
- イベント: `connection` `{ connected, paused }`、`battery`、`charging`、`gesture`、`imu`、`mic` `{ pcm: base64 }`、`homeLayout`、`state`
- 一時停止中・未接続のあいだは入力のイベントを流さない
- グラスの入力をプラグインに届ける前に、アプリが見て止められる（`PluginWebView` の `onGlassEvent`。例: 2回タップでプラグインを閉じるアプリ）。止めるかどうかはアプリが決める

## アプリから sabase を使う

### Android

アプリは自分の Application と Activity から sabase を呼ぶ（sabase の基底クラスを継承しない）。

```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SabaseAndroid.start(this, extensions = emptyList(), options = SabaseOptions(webDebugging = BuildConfig.DEBUG))
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SabaseAndroid.attach(this)   // グラスの選択画面・（許可があれば）前回のグラスへの接続・プラグインのための OS の許可
        setContent { /* アプリの画面。プラグインを動かすところに PluginWebView(plugin) を置く */ }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!SabaseAndroid.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }
}
```

### iOS

iOS の framework は1つしか入れられないので、sabase（と拡張）をまとめた KMP モジュールをアプリに作り、
そのモジュールで `SaberaAppSDK` という名前の framework を作る（sabase・拡張・SDK を `export` する）。見本は `launcher/shared/`。

```swift
init() {
    #if DEBUG
    Sabase.setUp(extensions: [...], webDebugging: true)
    #else
    Sabase.setUp(extensions: [...])
    #endif
}
```

画面は Compose の画面を `ComposeUIViewController` で包んで置く（見本は `Launcher_iosKt.LauncherViewController()`）。

### アプリが宣言するもの

sabase はアプリに権限や設定を押しつけない（sabase のライブラリのマニフェストは空）。アプリが自分で宣言する。見本は `launcher/src/main/AndroidManifest.xml` と `iosApp/Launcher/Info.plist`。

Android（マニフェスト）:

| 宣言 | 要るとき |
|---|---|
| `INTERNET` | いつも（プラグインの外への通信） |
| `BLUETOOTH_SCAN`・`BLUETOOTH_CONNECT`・`REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE` | グラスにつなぐとき |
| `uses-feature` `android.hardware.bluetooth_le`・`android.software.companion_device_setup` | グラスにつなぐとき（必須にするかはアプリが決める） |
| `service` `app.jigglass.ble.BleCompanionDeviceService`（`BIND_COMPANION_DEVICE_SERVICE`、`android.companion.CompanionDeviceService`） | グラスにつなぐとき（SDK のサービス） |
| `RECORD_AUDIO`・`CAMERA`・`ACCESS_FINE_LOCATION` | プラグインにマイク・カメラ・位置を使わせるアプリだけ（宣言が無いものは使わせられない） |
| `android:allowBackup="false"`（またはバックアップから除く設定） | キーなど端末の外に出したくない値を保存するアプリ |
| `networkSecurityConfig` で平文通信を許す | http の開発サーバーを開くアプリだけ（ランチャー） |

iOS（Info.plist）:

| 宣言 | 要るとき |
|---|---|
| `NSBluetoothAlwaysUsageDescription`、`NSAccessorySetupKitSupports`、`NSAccessorySetupBluetoothServices`、`UIBackgroundModes` の `bluetooth-central` | グラスにつなぐとき |
| `NSMicrophoneUsageDescription`・`NSCameraUsageDescription`・`NSLocationWhenInUseUsageDescription` | プラグインにマイク・カメラ・位置を使わせるアプリだけ |
| `NSAppTransportSecurity` の `NSAllowsLocalNetworking` | localhost などの開発サーバーを開くアプリだけ（ランチャー） |

## 自分のアプリを作る（プロジェクトに sabase を取り込む）

アプリごとに別のリポジトリを作り、sabase を git subtree で `sabase/` に取り込む。
見本のアプリ（`launcher/`・`launcher/shared/`・`iosApp/`・`app.json`・`plugins/`・Gradle の設定）をコピーして書き換えるのが早い。

```bash
# 取り込む（プロジェクトのリポジトリで。最初のコミットが要る）
git subtree add --prefix=sabase git@github.com:takashicompany/sabase.git main --squash

# sabase を新しくする
git subtree pull --prefix=sabase git@github.com:takashicompany/sabase.git main --squash
```

sabase 自体の修正は、sabase のリポジトリで直してコミット・push し、各プロジェクトで `subtree pull` する。

`settings.gradle.kts` では `:sabase` を `sabase/core` に向ける。

```kotlin
include(":sabase")
project(":sabase").projectDir = file("sabase/core")
```

iOS の Xcode プロジェクトは `iosApp/` をコピーし、`SABASE_DIR`（sabase の場所）、Kotlin の framework を作るタスク（アプリの KMP モジュールの `embedAndSignAppleFrameworkForXcode`）、
`FRAMEWORK_SEARCH_PATHS`（そのモジュールの `build/xcode-frameworks/...`）、`PRODUCT_BUNDLE_IDENTIFIER`、Info.plist を書き換える。

## キャンバスの見える範囲

キャンバスは 576×360 だが、グラスで見えるのはその一部のことがある。グラスの設定「表示の高さ（DISPLAY_HEIGHT_LEVEL）」
「表示の距離（DISPLAY_DISTANCE_LEVEL）」で、キャンバスが画面（640×480）のどこに置かれるかが変わり、はみ出した分は見えない。
sabase はつないだときにグラスの設定を読み（`readSettings`）、見える範囲を計算してプラグインに渡す
（`sabera.getVisibleCanvas()` と `visibleCanvas` イベント。アプリは `GlassSettings.visibleCanvas(commands.readSettings())`）。
公式ドキュメント（https://sdk.sabera.glass/ ）には置き場所・見える範囲の記載が無い。下の値は、グラスの個体や設定で変わることがある。

| 項目 | 値 |
|---|---|
| キャンバスの左上の置き場所 | 画面の (32 + 表示の距離, 60 + 表示の高さ)。設定 1 段 = 1px |
| 表示の高さ 90・距離 27 | 左上 (59, 150)。見えるのはキャンバスの y 0〜329（576×330。下 30px は画面の外） |
| 表示の高さ 60・距離 27 | 左上 (59, 120)。576×360 全部見える |
| 汎用テキスト・ホーム画面 | 表示の高さを 90→60 にすると、どちらも同じく 30px 上に動く |
| キャンバスの文字 | 1 行の高さ 38px。字の上端は箱の y+7〜9、下端 y+31（g などは y+36）。全角 1 字 28px（幅 576 に 20 字）、英数は字ごとに違う（数字 15、H 20、i 7 など） |
| 折り返し・切れ方 | 日本語は字の途中、英語は単語ごとに折り返す。箱は y + 高さ + 8 まで描かれる（高さ 44 の箱では、折り返した 2 行目の上の方が見えてしまう） |

## グラスの表示についての決まり

- ホームの要素の名前（`requestHomeLayout` の返事）は DATE・TIME・TEMPERATURE・NOTIFICATION_COUNT・NOTIFICATION_BELL・BATTERY・WEATHER_ICON・BLE_ICON・BLE_TEXT。配置の原点は画面の (27, 90)（= キャンバスの左上 − (32, 60)。推定）
- `sendHomeLayoutText` のフォントは SMALL と LARGE だけ（ほかは失敗する）
- `syncWeather` の気温は、プラグインから摂氏の整数で渡す（`syncWeather('TEMPERATURE', 24)` → ホームに「24°C」）。
  sabase がグラスの形式（Bluetooth コマンド仕様 0x0B 天気同期の「摂氏の整数値 + 273」）に直して送る
- キャンバスの動画: `sendCanvas` でキャンバスを開いてから `startCanvasAnimation` → `sendCanvasAnimationFrame` で出る。
  再生中に `sendCanvas`・`clearCanvas`（全消去）を送ると動画が止まり、以降のコマはグラスが捨てる。再生中の文字の更新は `sendCanvasElements` を使う。正しい順でも、まれに出ないことがある
- テレプロンプター: 状態が READY（再生前）の間、グラスは本文・時間・スクロールバーを出さない（本文は覚えている）。
  `sendTeleprompterStatus` で STARTED か PAUSED にすると出る
- 通知（`sendMessage`）の枠に出るのは name・title・text で、time は出ない。name は先頭 10 バイトまで
- ナビの状態が READY のときに `sendNaviLargeImage` を送っても、大きい地図は出ない（上の帯だけ）

## グラスの画面の取得（captureScreenshot）

SDK 1.3.1 の `GlassClient.captureScreenshot` を、プラグインから `sabera.captureScreenshot()` で使える。公式の決まり（https://sdk.sabera.glass/api/glass-client/capture-screenshot.html ）:

- グラスが開発ファームウェア（`CONFIG_APP_SCREEN_CAPTURE=y`）で動いていること。出荷ファームウェアでは無効（8 秒待って失敗する）
- 接続の前に SDK を開発向けにし（`setProd(false)`）、接続のときにグラスのログを購読する（`setSubscribeDeviceLogOnConnect(true)`）。ログの購読中はグラスが深いスリープに入らない
- 返るのは 640×480、左上から行の順、1 画素 1 バイト（0〜255、緑の明るさ 8 段階）。消灯中は直前の表示が残るので、点灯中の止まった画面で取る。3 回で表示が安定しなければ取れない

アプリがすること:

- 使うアプリだけ有効にする。Android は `SabaseOptions(screenCapture = true)`、iOS は `Sabase.setUp(screenCapture: true)`。sabase が上の SDK の設定をする（接続の後で変えたときはつなぎ直す）
- 取った画面を残したいときは `host.screenshotListener` を置く（`GlassScreenshot`: プラグイン・幅・高さ・画素・かかったミリ秒）

プラグインへの返事は `{ width, height, format: 'green8', pixels: Uint8Array, png: PNG の data URL（緑で描いたもの）, tookMs }`。
未接続・一時停止中・8 秒以内に届かない・表示が安定しない・ログの購読なし・取得中にもう一度、は理由つきのエラーになる。
`wrapGlassLink` で包んだつながりから取るには、包んだ側が `GlassCommands.captureScreenshot` を中のつながりへ渡す（渡さなければ「対応していない」のエラー）。

## 複数のアプリを使い分けるとき（接続を譲る）

グラスは同時に1つのアプリとしか話せない。

- Android はアプリごとにグラスを登録する。iOS は、別のアプリが登録済みのグラスを初めて使うとき、Bluetooth 設定でそのアプリへのアクセスを許可する
- 別のアプリ（sabase で作った別のアプリや公式アプリ）に切り替えるときは、今のアプリで一時停止（他のアプリに譲る）してから、次のアプリで接続する
- 戻ってきたら再開する。一時停止中はアプリを再起動しても自動ではつながらない
- グラスとつなぐ OS の許可は、つなぐ操作（`selectAndConnect` / `reconnectLast`）のときに求める。断られると `GlassPermissionException`（`permission` が `DENIED` か、OS がもう聞かない `BLOCKED`）を投げる。アプリは理由を出し、`BLOCKED` なら `openSettings()` で設定を開けるようにする。iOS では OS の設定でオフにされているときだけ `BLOCKED` になる（許可の確認は SDK がつなぐときに OS が出す）
- 切断は前回のグラスの記録を消す（Android では登録も外す）。譲るだけなら一時停止を使う

## 既知の制限

- ホーム画面の配置（`sendHomeLayout`・`sendHomeLayoutText`・`homeLayout` イベント）が使う型（`PacketCommandUtils` の中の型）は、Android ではクラスを名前で引いて同じ公開メソッドを呼ぶ（iOS と同じに使える）。
  アプリが R8 をかけても消えないよう、sabase の `consumer-rules.pro` で残している
- 通知（`sendMessage`）の `time` は Unix 時刻の秒（公式の決まり）。ミリ秒らしい値は `ok: false` を返す
- `state` の `firmware` は常に `null`（SDK からファームの版を取る手段を使っていない）
- Android でプラグインとやりとりするには、WebView が `WEB_MESSAGE_LISTENER` に対応している必要がある（Android 12 以上の更新された WebView なら対応）
- 画面に出さない実行の保存場所は、Android の WebView がプロファイルに対応していれば使い捨てのプロファイル、対応していなければ使い捨ての出どころ（閉じるときに消す）
- iOS の画面に出さない実行は、ウィンドウの裏に透明な WebView を置いて動かす（アプリが動いている必要がある）
- `sdk/sabera.js` は sabase が持つ（シミュレーターの sabera.js からアプリとのやりとりの部分が変わっている）。見本のプラグインだけを `scripts/sync-from-simulator.sh` で取り込み、
  sabera.js の違いは `scripts/diff-sabera-js.sh` で見て手で合わせる

## テスト

```bash
./gradlew :sabase:testDebugUnitTest :sabase:iosSimulatorArm64Test
./gradlew :sabase:connectedDebugAndroidTest     # 端末かエミュレーターが要る（本物の WebView で）
```

- sabase とプラグインのやりとり（hello と state、一時停止中の接続状態の意味、各種の命令と引数の読み取り、画像、結果を待つ命令、知らない命令、イベント、アプリによる入力の止め、閉じるときに戻す命令）
- 拡張の登録、グラスを使う順番（プラグイン優先・宣言）、端末へのプラグインの保存（保存の途中で落ちたときに前の版が残る）、プラグインごとの出どころとファイルの配り方、app.json の読み込み
- 本物の WebView で（Android は端末テスト、iOS はランチャーの `-sabaseSelfCheck`）: プラグイン同士で保存データ・cookie・ファイルが読めない、画面に出さない実行が本番の保存データに触れない、
  アプリが答えなければマイクを断る、別の出どころの枠からは命令が届かない

## ライセンス

sabase のコードは Apache License 2.0（`LICENSE`・`NOTICE`）。一部は Sabera App SDK Samples（Copyright 2026 株式会社jig.jp、Apache License 2.0）をもとにしている。
SABERA App SDK 本体には別途 SDK 利用規約が適用される。Android 版 SDK に含まれる libopus（BSD 3-Clause）の表記は `Notices` が持ち、アプリがお知らせ・ライセンスの画面に出す。
