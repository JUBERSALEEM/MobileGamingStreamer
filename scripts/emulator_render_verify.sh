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
adb shell am instrument -w -r -e class com.jubersaleem.mobilegamingstreamer.scene.SceneCompositorPixelTest \
  com.jubersaleem.mobilegamingstreamer.debug.test/androidx.test.runner.AndroidJUnitRunner \
  > render-probe-results/instrumentation.txt 2>&1
rc=$?
adb logcat -d > render-probe-results/logcat.txt
for name in 640x360-overlay-false 360x640-overlay-false 640x360-overlay-true; do
  adb exec-out run-as com.jubersaleem.mobilegamingstreamer.debug cat "files/render-probe/$name.png" > "render-probe-results/$name.png"
done
set -e
cat render-probe-results/instrumentation.txt
if [ "$rc" != 0 ] || ! grep -Eq 'OK \(3 tests\)' render-probe-results/instrumentation.txt; then
  echo '::error::Actual compositor pixel tests FAILED; see compositor-pixel-evidence'
  exit 1
fi
echo '::notice::Actual Android compositor pixel tests passed (3); not physical MediaProjection or receiver certification'
