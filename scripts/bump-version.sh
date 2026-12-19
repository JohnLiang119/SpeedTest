#!/usr/bin/env bash
# 版號工具（比照 AVD 的 scripts/bump-version.mjs）。版號只放在 app/build.gradle.kts。
#
#   scripts/bump-version.sh <版號>          把 versionName 改成 <版號>，versionCode +1
#   scripts/bump-version.sh --check <版號>  只檢查 versionName 是否等於 <版號>、versionCode 是否為正整數，不改檔
#   scripts/bump-version.sh --print         印出目前的 versionName
#
# --check 供雲端工作流程（.github/workflows/release.yml）在編譯前確認標籤與 App 版號一致，
# 避免發出「標籤 v1.0.5、App 自認 1.0.4」而讓 App 內更新無限提示的版本。
set -euo pipefail

FILE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/app/build.gradle.kts"
SEMVER='^[0-9]+\.[0-9]+\.[0-9]+$'

current_name() { sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]*)".*/\1/p' "$FILE" | head -n1; }
current_code() { sed -nE 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+).*/\1/p' "$FILE" | head -n1; }

usage() {
  echo "用法：scripts/bump-version.sh <版號>  或  scripts/bump-version.sh --check <版號>  或  --print" >&2
  echo "版號格式為 主.次.修，例如 1.0.1" >&2
  exit 2
}

[[ $# -ge 1 ]] || usage

if [[ "$1" == "--print" ]]; then
  current_name
  exit 0
fi

if [[ "$1" == "--check" ]]; then
  [[ $# -eq 2 && "$2" =~ $SEMVER ]] || usage
  name="$(current_name)"; code="$(current_code)"
  ok=true
  if [[ "$name" == "$2" ]]; then echo "✔ versionName：$name"; else echo "✘ versionName：$name（預期 $2）"; ok=false; fi
  if [[ "$code" =~ ^[1-9][0-9]*$ ]]; then echo "✔ versionCode：$code"; else echo "✘ versionCode：「$code」不是正整數"; ok=false; fi
  if [[ "$ok" != true ]]; then
    echo "版號不一致。請先執行 scripts/bump-version.sh $2" >&2
    exit 1
  fi
  exit 0
fi

[[ $# -eq 1 && "$1" =~ $SEMVER ]] || usage
new="$1"
old_name="$(current_name)"; old_code="$(current_code)"
[[ -n "$old_name" && "$old_code" =~ ^[0-9]+$ ]] || { echo "錯誤：在 $FILE 找不到 versionName／versionCode" >&2; exit 1; }
new_code=$((old_code + 1))
sed -i -E \
  -e "s/^([[:space:]]*versionName[[:space:]]*=[[:space:]]*)\"[^\"]*\"/\1\"$new\"/" \
  -e "s/^([[:space:]]*versionCode[[:space:]]*=[[:space:]]*)[0-9]+/\1$new_code/" \
  "$FILE"
echo "versionName：$old_name → $new"
echo "versionCode：$old_code → $new_code"
