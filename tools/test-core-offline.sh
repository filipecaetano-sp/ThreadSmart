#!/usr/bin/env bash
# Fallback local, não substitui Gradle/JUnit. Usa as asserções reais kotlin-test e uma anotação local.
set -euo pipefail
cd "$(dirname "$0")/.."
KOTLINC=$(command -v kotlinc)
KOTLIN_HOME=${KOTLIN_HOME:-$(cd "$(dirname "$(readlink -f "$KOTLINC")")/.." && pwd)}
KLIB="$KOTLIN_HOME/lib/kotlin-test.jar"
[[ -f "$KLIB" ]] || { echo 'kotlin-test.jar não encontrado'; exit 1; }
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
mapfile -d '' SOURCES < <(find core/src -name '*.kt' -print0)
"$KOTLINC" -version
"$KOTLINC" -Xallow-kotlin-package -Werror -jvm-target 17 -cp "$KLIB" "${SOURCES[@]}" tools/offline/{Test,Run}.kt -include-runtime -d "$TMP/core.jar"
java -cp "$TMP/core.jar:$KLIB" RunKt
