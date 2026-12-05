#!/bin/sh
# Emulator install-and-launch verification for the manual dispatch workflow.
#
# WHY THIS IS A FILE (not an inline `script:` block): android-emulator-runner
# splits its `script:` input into individual LINES and executes each line as a
# separate `sh -c` invocation (see its script-parser.ts). Multi-line
# if/for blocks are therefore syntax errors and shell variables do not survive
# from one line to the next. Keeping the logic in this POSIX-sh file and
# invoking it with a single `sh scripts/emulator_install_verify.sh` line
# sidesteps that trap entirely.
#
# Every gate emits a single-line VERIFY notice/error workflow command so the
# outcome of each phase is readable via the check-run annotations API even
# when run logs are unavailable. Exits nonzero on the first failed gate.
#
# Expects the direct APK artifact downloaded to ./apk/ and an already-booted
# emulator reachable via adb. Must stay POSIX-sh (dash) clean: validate with
# `sh -n scripts/emulator_install_verify.sh`.

echo "::notice::VERIFY phase=script-start result=OK shell=$0"
ls -la apk/ || echo "::error::VERIFY phase=list-apk-dir result=FAILED"
APK="$(find apk -name '*.apk' 2>/dev/null | head -n 1)"
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "::error::VERIFY phase=find-apk result=FAILED detail=no-apk-under-apk-dir"
  exit 1
fi
echo "::notice::VERIFY phase=find-apk result=OK apk=$APK bytes=$(stat -c%s "$APK" 2>/dev/null || echo unknown)"
echo "::notice::VERIFY phase=env result=OK sdkroot=${ANDROID_SDK_ROOT:-unset} adb=$(command -v adb || echo missing)"
AAPT=""
for CAND in "$ANDROID_SDK_ROOT/build-tools" "$ANDROID_HOME/build-tools" "$HOME/Android/Sdk/build-tools" /usr/local/lib/android/sdk/build-tools; do
  if [ -n "$CAND" ] && [ -d "$CAND" ]; then
    FOUND="$(find "$CAND" -type f -name aapt 2>/dev/null | sort | tail -n 1)"
    if [ -n "$FOUND" ]; then AAPT="$FOUND"; break; fi
  fi
done
if [ -z "$AAPT" ]; then AAPT="$(command -v aapt || true)"; fi
PACKAGE=""
if [ -n "$AAPT" ]; then
  BADGING="$("$AAPT" dump badging "$APK" 2>/dev/null || true)"
  PACKAGE="$(echo "$BADGING" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")"
fi
if [ -z "$PACKAGE" ]; then
  PACKAGE="com.jubersaleem.mobilegamingstreamer"
  echo "::notice::VERIFY phase=identity result=FALLBACK aapt=${AAPT:-missing} package=$PACKAGE"
else
  echo "$BADGING" | head -n 1 | cut -c1-250 | sed 's/^/::notice::VERIFY phase=badging /'
  echo "::notice::VERIFY phase=identity result=OK package=$PACKAGE"
fi
INSTALL_OUT="$(adb install -r "$APK" 2>&1)"
echo "$INSTALL_OUT"
if echo "$INSTALL_OUT" | grep -q '^Success'; then
  echo "::notice::VERIFY phase=install result=OK package=$PACKAGE"
else
  echo "::error::VERIFY phase=install result=FAILED package=$PACKAGE detail=$(echo "$INSTALL_OUT" | tr '\n' '|' | cut -c1-1200)"
  exit 1
fi
adb shell pm dump "$PACKAGE" 2>/dev/null | grep -m2 -E 'versionName|codePath' | tr '\n' '|' | cut -c1-300 | sed 's/^/::notice::VERIFY phase=dumpsys /' || true
MONKEY_OUT="$(adb shell monkey -p "$PACKAGE" -c android.intent.category.LAUNCHER 1 2>&1)"
echo "$MONKEY_OUT"
echo "::notice::VERIFY phase=launch-intent result=SENT detail=$(echo "$MONKEY_OUT" | tr '\n' '|' | cut -c1-300)"
sleep 5
mkdir -p emulator-shots
adb exec-out screencap -p > emulator-shots/launch.png || echo "::error::VERIFY phase=screenshot-launch result=FAILED"
PID="$(adb shell pidof "$PACKAGE" 2>/dev/null | tr -d '\r')"
if [ -z "$PID" ]; then
  LOGTAIL="$(adb logcat -d 2>/dev/null | grep -i -E 'fatal|exception|AndroidRuntime' | tail -n 12 | tr '\n' '|' | cut -c1-1500)"
  if [ -z "$LOGTAIL" ]; then LOGTAIL="no-fatal-lines"; fi
  echo "::error::VERIFY phase=process-alive result=FAILED package=$PACKAGE logcat=$LOGTAIL"
  exit 1
fi
echo "::notice::VERIFY phase=process-alive result=OK package=$PACKAGE pid=$PID"
sleep 5
adb exec-out screencap -p > emulator-shots/running.png || echo "::error::VERIFY phase=screenshot-running result=FAILED"
PID2="$(adb shell pidof "$PACKAGE" 2>/dev/null | tr -d '\r')"
if [ -n "$PID2" ]; then
  echo "::notice::VERIFY phase=still-alive-after-10s result=OK pid=$PID2"
else
  echo "::error::VERIFY phase=still-alive-after-10s result=FAILED"
  exit 1
fi
# Capture the real Stream page of the installed candidate, not a Compose fixture.
# Fresh CI AVD has no user account or stream credentials. This does not assert
# live streaming or reference-image similarity.
if adb shell am start -n "$PACKAGE/com.jubersaleem.mobilegamingstreamer.MainActivity" \
    --es com.jubersaleem.mobilegamingstreamer.extra.OPEN_PAGE STREAM >/dev/null 2>&1; then
  sleep 3
  adb exec-out screencap -p > emulator-shots/stream-page.png || echo "::warning::Stream page screenshot unavailable"
fi
{
  echo "## Emulator install verification"
  echo "- APK: $(basename "$APK")"
  echo "- package: $PACKAGE"
  echo "- install: Success"
  echo "- launch: running (pid $PID)"
} >> "$GITHUB_STEP_SUMMARY"
echo "::notice::VERIFY phase=script-end result=OK"
