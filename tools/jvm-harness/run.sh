#!/usr/bin/env bash
# Broad Android/JVM verification runner. This deliberately delegates source
# census, generated sources and dependency resolution to the real Gradle
# project. The pure-Kotlin fast subset remains tools/jvm-harness/run-pipeline.py.
#
# Usage: run.sh [repo-dir]
set -uo pipefail
HARNESS_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO="${1:-$HARNESS_DIR/../..}"
cd "$REPO" || exit 2
REPO="$(pwd -P)"

if [[ -n "${MGS_GRADLE_EXECUTABLE:-}" ]]; then
    if [[ ! -x "$MGS_GRADLE_EXECUTABLE" ]]; then
        echo "Gradle executable is not runnable: $MGS_GRADLE_EXECUTABLE. No checks executed." >&2
        exit 2
    fi
    GRADLE=("$MGS_GRADLE_EXECUTABLE")
elif [[ -x "$REPO/gradlew" ]]; then
    GRADLE=("$REPO/gradlew")
elif command -v gradle >/dev/null 2>&1; then
    GRADLE=("$(command -v gradle)")
else
    echo "Missing Gradle wrapper/system Gradle. Install the pinned project toolchain; no checks executed." >&2
    exit 2
fi

EXPECTED_GRADLE_VERSION="8.13"
GRADLE_VERSION_OUTPUT="$("${GRADLE[@]}" --version 2>&1)"
GRADLE_VERSION_STATUS=$?
GRADLE_VERSION="$(printf '%s\n' "$GRADLE_VERSION_OUTPUT" | sed -nE 's/^Gradle ([0-9][^[:space:]]*).*/\1/p' | head -n 1)"
if [[ "$GRADLE_VERSION_STATUS" -ne 0 || -z "$GRADLE_VERSION" ]]; then
    echo "Unable to read Gradle version from ${GRADLE[*]} --version. No checks executed." >&2
    printf '%s\n' "$GRADLE_VERSION_OUTPUT" >&2
    exit 2
fi
if [[ "$GRADLE_VERSION" != "$EXPECTED_GRADLE_VERSION" ]]; then
    echo "Gradle $EXPECTED_GRADLE_VERSION is required (found $GRADLE_VERSION). No checks executed." >&2
    exit 2
fi

if ! command -v java >/dev/null 2>&1 || ! command -v javac >/dev/null 2>&1; then
    echo "Missing JDK runtime/compiler on PATH. Set up the project JDK 17 before running Gradle; no checks executed." >&2
    exit 2
fi
EXPECTED_JAVA_MAJOR="17"
JAVA_VERSION_OUTPUT="$(java -version 2>&1)"
JAVA_VERSION_STATUS=$?
JAVA_MAJOR="$(printf '%s\n' "$JAVA_VERSION_OUTPUT" | sed -nE 's/.*version "([0-9]+)(\.[0-9]+)?.*/\1/p' | head -n 1)"
JAVAC_VERSION_OUTPUT="$(javac -version 2>&1)"
JAVAC_VERSION_STATUS=$?
JAVAC_MAJOR="$(printf '%s\n' "$JAVAC_VERSION_OUTPUT" | sed -nE 's/^javac ([0-9]+).*/\1/p' | head -n 1)"
if [[ "$JAVA_VERSION_STATUS" -ne 0 || "$JAVAC_VERSION_STATUS" -ne 0 || -z "$JAVA_MAJOR" || -z "$JAVAC_MAJOR" ]]; then
    echo "Unable to identify both Java runtime and compiler versions. No checks executed." >&2
    printf '%s\n%s\n' "$JAVA_VERSION_OUTPUT" "$JAVAC_VERSION_OUTPUT" >&2
    exit 2
fi
if [[ "$JAVA_MAJOR" != "$EXPECTED_JAVA_MAJOR" || "$JAVAC_MAJOR" != "$EXPECTED_JAVA_MAJOR" ]]; then
    echo "JDK $EXPECTED_JAVA_MAJOR is required (java=$JAVA_MAJOR, javac=$JAVAC_MAJOR). No checks executed." >&2
    exit 2
fi

OUT="${MGS_JVM_OUTPUT_DIR:-$HARNESS_DIR/out/broad-gradle}"
mkdir -p "$OUT"
LOG="$OUT/gradle-test.log"
SUMMARY="$OUT/test-summary.txt"
CLASSES="$OUT/test-classes.txt"
START_NS="$(python3 -c 'import time; print(time.time_ns())')" || exit 2

# All source sets and project/module dependencies are compiled by Android Gradle
# Plugin/Kotlin, including generated YouTube protobuf, Compose and Android APIs.
# The three modules with JVM test source sets are all run; project encoder
# modules are compiled transitively as production dependencies of :app.
TASKS=(
    :scene-engine:compileDebugKotlin
    :rootencoder-encoder:compileDebugKotlin
    :rootencoder-library:compileDebugKotlin
    :rtmp-transport:compileDebugKotlin
    :app:compileDebugKotlin
    :app:compileDebugAndroidTestKotlin
    :scene-engine:compileDebugAndroidTestKotlin
    :app:testDebugUnitTest
    :scene-engine:testDebugUnitTest
    :rtmp-transport:testDebugUnitTest
)

printf 'Broad Gradle verification: %s\n' "${GRADLE[*]}"
printf 'Project: %s\nOutput: %s\n' "$REPO" "$OUT"
printf 'Tasks: %s\n' "${TASKS[*]}"
set +e
"${GRADLE[@]}" "${TASKS[@]}" --no-daemon --no-parallel --continue --rerun-tasks --console=plain --stacktrace 2>&1 | tee "$LOG"
GRADLE_STATUS=${PIPESTATUS[0]}
set -e

set +e
python3 "$REPO/scripts/report_gradle_test_results.py" \
    --repo "$REPO" \
    --output "$SUMMARY" \
    --classes-file "$CLASSES" \
    --since-ns "$START_NS"
REPORT_STATUS=$?
set -e
printf '\nGradle exit: %s\nTest-report exit: %s\n' "$GRADLE_STATUS" "$REPORT_STATUS"
if [[ "$GRADLE_STATUS" -ne 0 || "$REPORT_STATUS" -ne 0 ]]; then
    exit 1
fi
exit 0
