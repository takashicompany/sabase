# sabase

スマートグラス「SABERA」で動くものを、**HTML と JavaScript で書ける**ようにするライブラリです。
Android と iOS のアプリに組み込んで使います。

SABERA の公式 SDK は Kotlin / Swift から使うものです。sabase をアプリに入れると、アプリの中の WebView で開いたウェブページから、JavaScript でグラスを操作できるようになります。

jig.jp 公式のものではありません。

## 何ができるか

ウェブページの JavaScript から、次のことができます。

- グラスに文字・画像・図形・アニメーションを出す
- グラスのタップ・ダブルタップ・長押しを受け取る
- グラスのマイクの音、頭の向きを受け取る
- 通知、テレプロンプター、翻訳、ナビなど、SABERA に用意されている画面を使う
- スマホ側の画面には、同じページがそのまま出る（ボタンや設定を置ける）

同じページが、Android と iOS の両方でそのまま動きます。

```html
<script src="sabera.js"></script>
<script>
  sabera.ready().then(() => {
    sabera.enterEmptyScreenPage();
    sabera.sendEmptyScreenContent('こんにちは');     // グラスに文字を出す
  });
  sabera.on('gesture', (e) => console.log(e.type));   // グラスのタップを受け取る
</script>
```

sabase では、こうしてグラスを操作するウェブページのことを「プラグイン」と呼びます。

## しくみ

```
ウェブページ（HTML + JavaScript）  ⇄  sabase  ⇄  SABERA の公式 SDK  ⇄  グラス
        └── アプリの中の WebView で動く ──┘
```

- sabase は、アプリに置く「WebView の部品」と、ページが読み込む `sabera.js` を用意します。
- グラスとの接続（選ぶ・つなぐ・切る）も、sabase の API で行えます。
- ページごとに保存データを分ける、マイクや位置情報を使う前にアプリへ確認する、といった安全のための仕組みが入っています。

## 試す

見本のアプリ「sabase launcher」が入っています。見本のページを3つ同梱していて、URL を入れて自分のページを開くこともできます。

| 最初の画面 | 見本のページ |
|---|---|
| ![](screenshots/android-home.png) | ![](screenshots/android-showcase.png) |

準備するもの: JDK 17 以上、Android SDK、（iOS は）Xcode。`local.properties` に Android SDK の場所を書きます（例: `sdk.dir=/path/to/android-sdk`）。

```bash
./gradlew :launcher:installDebug      # Android: つないだ端末に入れる
```

iOS は `iosApp/Launcher.xcodeproj` を Xcode で開き、Signing の Team を自分のものにして Run します。

グラスが手元に無くても、ブラウザで表示を確かめられるシミュレーターがあります: https://github.com/takashicompany/sabera-web-simulator

## 自分のアプリに組み込む

Android の場合の最小の形です。

```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SabaseAndroid.start(this)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SabaseAndroid.attach(this)
        setContent { PluginWebView(plugin) }   // ここでウェブページが動く
    }
}
```

iOS での組み込み、アプリに必要な権限、プロジェクトへの取り込み方は docs/reference.md にあります。

## もっと詳しく

- docs/reference.md — 機能の一覧、プラグインの書き方、アプリへの組み込み、グラスの表示の細かい決まり、既知の制限、テスト
- sdk/sabera.js — JavaScript から使える関数の一覧と説明
- plugins/ — 見本のページ（全機能を試す showcase、首を振って遊ぶ dodge、マイクの音量を出す mic-meter）
- SABERA の公式ドキュメント: https://sdk.sabera.glass/

## 動作の条件

- SABERA App SDK 1.3.1
- Android 12 以上、iOS 18.2 以上

## ライセンス

MIT（`LICENSE`）。一部は Sabera App SDK Samples（Copyright 2026 株式会社jig.jp、Apache License 2.0）をもとにしていて、その部分には Apache License 2.0（`LICENSE-APACHE`・`NOTICE`）が適用されます。
SABERA App SDK 本体には、別に SDK の利用規約が適用されます。
