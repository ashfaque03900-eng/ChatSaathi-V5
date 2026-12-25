#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
test -n "$sdk"
android_jar="$(find "$sdk/platforms" -name android.jar -type f | sort -V | tail -n 1)"
test -f "$android_jar"
json="$tmp/json.jar"
curl --fail --silent --show-error --location --retry 3 \
  https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar \
  --output "$json"
base="$root/app/src/main/java/helium314/keyboard/latin/ai"
kotlinc -cp "$json:$android_jar" \
  "$base/ReplyRules.kt" "$base/AiOptions.kt" "$root/tools/V6AiSmokeTest.kt" \
  -include-runtime -d "$tmp/v6-rules.jar"
java -cp "$tmp/v6-rules.jar:$json:$android_jar" helium314.keyboard.latin.ai.V6AiSmokeTestKt
