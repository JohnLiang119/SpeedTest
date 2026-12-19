#!/usr/bin/env bash
# 網速測試 進版腳本：版號只放在 app/build.gradle.kts。
#
#   scripts/bump-version.sh 1.0.1          進版到 1.0.1（versionName 改為 1.0.1，versionCode 自動 +1）
#   scripts/bump-version.sh --check 1.0.1  只檢查 versionName 是否等於 1.0.1，不改檔
#   scripts/bump-version.sh --print        印出目前的 versionName
#
# --check 供雲端工作流程（.github/workflows/release.yml）在編譯前確認標籤與 App 版號一致。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FILE="$ROOT/app/build.gradle.kts"

current_name() { sed -nE 's/^[[:space:]]*versionName = "([^"]+)".*/\1/p' "$FILE" | head -n1; }
current_code() { sed -nE 's/^[[:space:]]*versionCode = ([0-9]+).*/\1/p' "$FILE" | head -n1; }

name="$(current_name)"; code="$(current_code)"
[[ -n "$name" && -n "$code" ]] || { echo "錯誤：在 $FILE 找不到 versionName／versionCode" >&2; exit 1; }

valid() { [[ "$1" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "錯誤：版號須為 X.Y.Z 格式：$1" >&2; exit 1; }; }

case "${1:-}" in
  --print)
    echo "$name"
    ;;
  --check)
    want="${2:-}"; valid "$want"
    if [[ "$name" != "$want" ]]; then
      echo "錯誤：app/build.gradle.kts 的 versionName 為 $name，與 $want 不符" >&2
      exit 1
    fi
    echo "版號一致：$name（versionCode $code）"
    ;;
  "" | -h | --help)
    sed -n '2,8p' "$0"; exit 1
    ;;
  *)
    new="$1"; valid "$new"
    newcode=$((code + 1))
    sed -i -E "s/^([[:space:]]*versionName = \")[^\"]+(\".*)/\1$new\2/" "$FILE"
    sed -i -E "s/^([[:space:]]*versionCode = )[0-9]+(.*)/\1$newcode\2/" "$FILE"
    [[ "$(current_name)" == "$new" && "$(current_code)" == "$newcode" ]] || { echo "錯誤：改寫失敗" >&2; exit 1; }
    echo "已進版：$name（$code）→ $new（$newcode）"
    ;;
esac
