#!/bin/sh
# 見本のプラグイン（plugins/）を、隣のシミュレーター（../simulator）の examples/ から取り込み直す。
# sdk/sabera.js は sabase が持つもの（アプリとのやりとりの決まりが sabase 側で変わるため）なので取り込まない。
# シミュレーター側の sabera.js の変更を入れるときは、差分を見て手で合わせる（scripts/diff-sabera-js.sh）。
#   使い方: scripts/sync-from-simulator.sh [シミュレーターのフォルダ]
set -eu
here=$(cd "$(dirname "$0")/.." && pwd)
sim=${1:-"$here/../simulator"}
[ -d "$sim/examples" ] || { echo "シミュレーターが見つからない: $sim" >&2; exit 1; }
mkdir -p "$here/plugins"
for d in "$sim"/examples/*/; do
  name=$(basename "$d")
  rm -rf "$here/plugins/$name"
  cp -R "$d" "$here/plugins/$name"
done
echo "取り込んだ: plugins/ ($(ls "$sim/examples" | tr '\n' ' '))"
