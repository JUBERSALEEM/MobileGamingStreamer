#!/usr/bin/env bash
# Runs inside the existing API34 install-verification job, not a separate dispatch.
set -euo pipefail
mkdir -p render-probe-results
app="$(find render-probe-apks -name 'app-debug.apk' -print -quit)"
test="$(find render-probe-apks -name '*androidTest.apk' -print -quit)"
test -n "$app" && test -n "$test"
adb install -r "$app"
adb install -r "$test"
adb logcat -c
set +e
adb shell am instrument -w -r -e class com.jubersaleem.mobilegamingstreamer.capture.IndependentProjectionStartupTest,com.jubersaleem.mobilegamingstreamer.capture.DirectSceneGpuTest,com.jubersaleem.mobilegamingstreamer.capture.DestinationSceneGpuTest,com.jubersaleem.mobilegamingstreamer.scene.SceneCompositorPixelTest,com.jubersaleem.mobilegamingstreamer.scene.ProjectionCapturePixelTest,com.jubersaleem.mobilegamingstreamer.scene.LocalSceneDesignerServiceTest,com.jubersaleem.mobilegamingstreamer.diagnostics.StreamIncidentTest \
  com.jubersaleem.mobilegamingstreamer.debug.test/androidx.test.runner.AndroidJUnitRunner \
  > render-probe-results/instrumentation.txt 2>&1
rc=$?
adb logcat -d > render-probe-results/logcat.txt
# Pull only synthetic images created by this test class.
for name in $(adb shell run-as com.jubersaleem.mobilegamingstreamer.debug ls files/render-probe | tr -d '\r'); do
  case "$name" in *-overlay-*.png) adb exec-out run-as com.jubersaleem.mobilegamingstreamer.debug cat "files/render-probe/$name" > "render-probe-results/$name" ;; esac
done
set -e
cat render-probe-results/instrumentation.txt
if [ "$rc" != 0 ] || ! grep -Eq 'OK \(24 tests\)' render-probe-results/instrumentation.txt; then
  echo '::error::Actual compositor pixel tests FAILED; see compositor-pixel-evidence'
  exit 1
fi
echo '::notice::Actual Android compositor pixel and incident storage tests passed (24); includes emulator MediaProjection, not physical-device or receiver certification'
