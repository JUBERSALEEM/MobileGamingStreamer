#!/bin/bash
# Local JVM harness: compiles the repo's pure-Kotlin main + test
# sources with the pip-bundled kotlinc and runs every @Test via
# RunnerKt. Android/Compose/Robolectric files are excluded by import
# census (only android.media.* is stubbed). Must run with cwd at the
# REPO ROOT (structural tests read the source tree from disk).
#
# Usage: run.sh [repo-dir]
set -u
HARNESS_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO="${1:-/home/user/MobileGamingStreamer}"
cd "$REPO" || exit 2
REPO="$(pwd -P)"

DIST="${MGS_KOTLIN_TOOLS:-$REPO/.cache/kotlin-tools}"
JAVA="$DIST/jdk4py/java-runtime/bin/java"
shopt -s nullglob
kernels=("$DIST"/run_kotlin_kernel/jars/kotlin-jupyter-kernel-*-all.jar)
stdlibs=()
for jar in "$DIST"/run_kotlin_kernel/jars/kotlin-stdlib-[0-9]*.jar; do
    [[ "$jar" == *-sources.jar || "$jar" == *-javadoc.jar ]] || stdlibs+=("$jar")
done
shopt -u nullglob
if [[ ! -x "$JAVA" || ${#kernels[@]} -eq 0 || ${#stdlibs[@]} -eq 0 ]]; then
    echo "Missing local JVM/Kotlin compiler at $DIST; set MGS_KOTLIN_TOOLS. No checks executed." >&2
    exit 2
fi
KJAR="${kernels[0]}"
STDLIB="${stdlibs[0]}"
KOTLINC=( "$JAVA" -Xmx3g --enable-native-access=ALL-UNNAMED -cp "$KJAR" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler )

# Isolate this destructive build directory from the other focused harnesses.
OUT="$HARNESS_DIR/out/broad"
MAIN_CLASSES="$OUT/main-classes"
TEST_CLASSES="$OUT/test-classes"
rm -rf "$OUT"
mkdir -p "$MAIN_CLASSES" "$TEST_CLASSES"

# Import census: a file is harness-compilable unless it imports an
# unstubbed framework (androidx / non-media android / Robolectric /
# vendor SDKs / okhttp3 — only test helpers use it) or lives under uitest/.
is_excluded() {
    case "$1" in
        *"/uitest/"*) return 0 ;;
    esac
    grep -qP '^import (androidx\.|android\.(?!media)|org\.robolectric|com\.pedro|com\.google|okhttp3)' "$1"
}

MAIN_LIST="$OUT/main-files.txt"
TEST_LIST="$OUT/test-files.txt"
EXCLUDE_LIST="$HARNESS_DIR/exclude-tests.txt"
: > "$MAIN_LIST"
: > "$TEST_LIST"
while IFS= read -r f; do
    if ! is_excluded "$f"; then printf '%s\n' "$f" >> "$MAIN_LIST"; fi
done < <(find app/src/main -name "*.kt" | sort)
while IFS= read -r f; do
    if ! is_excluded "$f" && ! grep -qxF "$f" "$EXCLUDE_LIST"; then printf '%s\n' "$f" >> "$TEST_LIST"; fi
done < <(find app/src/test -name "*.kt" | sort)
echo "main files: $(wc -l < "$MAIN_LIST"), test files: $(wc -l < "$TEST_LIST")"

compile_list() { # $1 = list file, $2 = out dir, $3 = classpath, rest = extra args
    local list="$1" out="$2" cp="$3"; shift 3
    "${KOTLINC[@]}" -no-stdlib -cp "$cp" -d "$out" "$@" @"$list" 2>&1 \
        | grep -vP "^(warning: unable to find kotlin-(stdlib|script-runtime)\.jar|WARNING: )"
    return "${PIPESTATUS[0]}"
}

echo "--- compiling stubs + main ---"
MAIN_ERR="$OUT/main-errors.txt"
{
    for s in "$HARNESS_DIR"/stubs/*.kt; do echo "$s"; done
    cat "$MAIN_LIST"
} > "$OUT/main-all.txt"
if ! compile_list "$OUT/main-all.txt" "$MAIN_CLASSES" "$STDLIB" > "$MAIN_ERR"; then
    echo "MAIN COMPILATION FAILED"; tail -30 "$MAIN_ERR"; exit 1
fi
if grep -q "error:" "$MAIN_ERR"; then
    echo "MAIN COMPILATION FAILED"; grep "error:" "$MAIN_ERR" | head -20; exit 1
fi

echo "--- compiling tests + runner ---"
TEST_ERR="$OUT/test-errors.txt"
{
    echo "$HARNESS_DIR/Runner.kt"
    cat "$TEST_LIST"
} > "$OUT/test-all.txt"
if ! compile_list "$OUT/test-all.txt" "$TEST_CLASSES" "$STDLIB:$MAIN_CLASSES" -Xfriend-paths="$MAIN_CLASSES" > "$TEST_ERR"; then
    echo "TEST COMPILATION FAILED"; tail -30 "$TEST_ERR"; exit 1
fi
if grep -q "error:" "$TEST_ERR"; then
    echo "TEST COMPILATION FAILED"; grep "error:" "$TEST_ERR" | head -20; exit 1
fi
echo "compilation OK"

"$JAVA" -cp "$MAIN_CLASSES:$TEST_CLASSES:$STDLIB" RunnerKt "$TEST_CLASSES"
