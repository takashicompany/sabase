#!/bin/sh
# シミュレーターの sabera.js と sabase の sabera.js の違いを見る（取り込むときは手で合わせる）
#   使い方: scripts/diff-sabera-js.sh [シミュレーターのフォルダ]
here=$(cd "$(dirname "$0")/.." && pwd)
sim=${1:-"$here/../simulator"}
diff -u "$sim/sdk/sabera.js" "$here/sdk/sabera.js"
