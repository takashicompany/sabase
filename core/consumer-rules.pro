# sabase は Android でホーム画面の配置の型（SDK の PacketCommandUtils の入れ子のクラス）を名前で引いて使う。
# アプリが R8 をかけても名前とメソッドが残るようにする。
-keep class app.jigglass.glass.PacketCommandUtils$HomeLayoutKey$* { *; }
-keep class app.jigglass.glass.PacketCommandUtils$Response$HomeLayout { *; }
