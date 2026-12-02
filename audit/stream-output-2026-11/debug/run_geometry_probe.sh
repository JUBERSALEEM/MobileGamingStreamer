#!/usr/bin/env bash
# Set JAVA_BIN, KOTLIN_COMPILER_JAR (compiler-containing JAR), KOTLIN_STDLIB_JAR.
# Dependency artifacts/output remain outside Git; no application source is changed.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
: "${JAVA_BIN:?Set JAVA_BIN}"
: "${KOTLIN_COMPILER_JAR:?Set KOTLIN_COMPILER_JAR}"
: "${KOTLIN_STDLIB_JAR:?Set KOTLIN_STDLIB_JAR}"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
base=app/src/main/java/com/jubersaleem/mobilegamingstreamer
"$JAVA_BIN" -cp "$KOTLIN_COMPILER_JAR" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -cp "$KOTLIN_STDLIB_JAR" -d "$out" \
  "$base/capture/OutputTransform.kt" "$base/capture/CaptureTextureTransform.kt" \
  "$base/destinations/DestinationProfile.kt" \
  "$base/scene/SceneCompositorController.kt" "$base/scene/SceneFrameHandoff.kt" \
  "$base/scene/SceneSourceLifecycle.kt" \
  audit/stream-output-2026-11/debug/GeometryProbe.kt
"$JAVA_BIN" -cp "$out:$KOTLIN_STDLIB_JAR" GeometryProbeKt
