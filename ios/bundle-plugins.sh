#!/bin/sh
# Xcode のビルド中に呼ぶ。アプリの app.json と plugins/、sabase の sdk/sabera.js を
# アプリのバンドルの sabase/ に入れる（Android の assets/sabase/ と同じ並び）。
#   使い方: bundle-plugins.sh <アプリのフォルダ> <sabase のフォルダ>
set -eu
app_root=$1
sabase_dir=$2
dest="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH/sabase"
rm -rf "$dest"
mkdir -p "$dest/sdk" "$dest/plugins"
[ -f "$app_root/app.json" ] && cp "$app_root/app.json" "$dest/app.json"
[ -d "$app_root/plugins" ] && cp -R "$app_root/plugins/." "$dest/plugins/"
cp "$sabase_dir/sdk/sabera.js" "$dest/sdk/sabera.js"
