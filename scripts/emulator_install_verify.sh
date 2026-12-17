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
# Bound adb client calls: an unresponsive emulator must fail with a useful
# annotation instead of consuming the workflow's full 40-minute timeout.
ADB_TIMEOUT_BIN="$(command -v timeout || true)"
if [ -z "$ADB_TIMEOUT_BIN" ]; then
  echo "::error::VERIFY phase=adb-timeout-guard result=FAILED detail=coreutils-timeout-missing"
  exit 1
fi
adb_limited() {
  seconds="$1"
  shift
  "$ADB_TIMEOUT_BIN" --signal=TERM --kill-after=5s "${seconds}s" adb "$@"
}
recover_adb() {
  # AVD transport can briefly close while the guest is booting or resuming.
  # Reconnect only offline transports, then wait a bounded interval for adb.
  adb_limited 8 reconnect offline >/dev/null 2>&1 || true
  adb_limited 8 start-server >/dev/null 2>&1 || true
  adb_limited 15 wait-for-device >/dev/null 2>&1 || true
}
capture_screenshot() {
  phase="$1"
  path="$2"
  capture_rc=1
  bytes=0
  attempt=1
  while [ "$attempt" -le 3 ]; do
    : >"$path"
    : >"$path.stderr"
    capture_rc=0
    adb_limited 30 exec-out screencap -p >"$path" 2>"$path.stderr" || capture_rc=$?
    bytes="$(stat -c%s "$path" 2>/dev/null || echo 0)"
    if [ "$capture_rc" -eq 0 ] && [ "$bytes" -gt 0 ]; then
      echo "::notice::VERIFY phase=$phase result=OK bytes=$bytes attempt=$attempt"
      rm -f "$path.stderr"
      return 0
    fi
    if [ "$attempt" -lt 3 ]; then
      recover_adb
      sleep 2
    fi
    attempt=$((attempt + 1))
  done
  detail="$(tr '\n' '|' <"$path.stderr" 2>/dev/null | cut -c1-300)"
  [ -n "$detail" ] || detail="empty-screenshot-or-adb-timeout"
  echo "::warning::VERIFY phase=$phase result=UNAVAILABLE adb_exit=$capture_rc attempts=3 detail=$detail"
  rm -f "$path" "$path.stderr"
  return 0
}

echo "::notice::VERIFY phase=script-start result=OK shell=$0 adb-timeout=enabled"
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
INSTALL_OUT="$(adb_limited 180 install -r "$APK" 2>&1)"
INSTALL_RC=$?
echo "$INSTALL_OUT"
if [ "$INSTALL_RC" -eq 0 ] && echo "$INSTALL_OUT" | grep -q '^Success'; then
  echo "::notice::VERIFY phase=install result=OK package=$PACKAGE"
else
  echo "::error::VERIFY phase=install result=FAILED adb_exit=$INSTALL_RC package=$PACKAGE detail=$(echo "$INSTALL_OUT" | tr '\n' '|' | cut -c1-1200)"
  exit 1
fi
DUMPSYS_OUT="$(adb_limited 30 shell pm dump "$PACKAGE" 2>/dev/null)"
DUMPSYS_RC=$?
if [ "$DUMPSYS_RC" -eq 0 ]; then
  DUMPSYS_SHORT="$(printf '%s\n' "$DUMPSYS_OUT" | grep -E 'versionName|codePath' | head -n 2 | tr '\n' '|' | cut -c1-300)"
  [ -n "$DUMPSYS_SHORT" ] && echo "::notice::VERIFY phase=dumpsys $DUMPSYS_SHORT" || echo "::warning::VERIFY phase=dumpsys result=NO_IDENTITY_LINES"
else
  echo "::warning::VERIFY phase=dumpsys result=UNAVAILABLE adb_exit=$DUMPSYS_RC"
fi
MONKEY_OUT="$(adb_limited 30 shell monkey -p "$PACKAGE" -c android.intent.category.LAUNCHER 1 2>&1)"
MONKEY_RC=$?
echo "$MONKEY_OUT"
if [ "$MONKEY_RC" -eq 0 ]; then
  echo "::notice::VERIFY phase=launch-intent result=SENT detail=$(echo "$MONKEY_OUT" | tr '\n' '|' | cut -c1-300)"
else
  echo "::error::VERIFY phase=launch-intent result=FAILED adb_exit=$MONKEY_RC detail=$(echo "$MONKEY_OUT" | tr '\n' '|' | cut -c1-500)"
  exit 1
fi
sleep 5
mkdir -p emulator-shots
capture_screenshot screenshot-launch emulator-shots/launch.png
PID=""
PID_RC=1
for attempt in 1 2 3 4 5; do
  PID_OUT="$(adb_limited 15 shell pidof "$PACKAGE" 2>/dev/null)"
  PID_RC=$?
  PID="$(printf '%s' "$PID_OUT" | tr -d '\r')"
  if [ "$PID_RC" -eq 0 ] && [ -n "$PID" ]; then break; fi
  PID=""
  if [ "$attempt" -lt 5 ]; then
    echo "::warning::VERIFY phase=process-alive result=RETRY attempt=$attempt adb_exit=$PID_RC"
    recover_adb
    sleep 2
  fi
done
if [ -z "$PID" ]; then
  DEVICE_OUT="$(adb_limited 8 devices -l 2>&1)"
  DEVICE_RC=$?
  DEVICE_STATE="$(printf '%s' "$DEVICE_OUT" | tr '\n' '|' | cut -c1-500)"
  [ -n "$DEVICE_STATE" ] || DEVICE_STATE="unavailable"
  BOOT_OUT="$(adb_limited 10 shell getprop sys.boot_completed 2>&1)"
  BOOT_RC=$?
  BOOT_STATE="$(printf '%s' "$BOOT_OUT" | tr -d '\r\n' | cut -c1-80)"
  [ -n "$BOOT_STATE" ] || BOOT_STATE="unavailable"
  ACTIVITY_OUT="$(adb_limited 12 shell dumpsys activity activities 2>&1)"
  ACTIVITY_RC=$?
  ACTIVITY_STATE="$(printf '%s\n' "$ACTIVITY_OUT" | grep -E "ResumedActivity|mResumedActivity|topResumedActivity|$PACKAGE" | tail -n 8 | tr '\n' '|' | cut -c1-1000)"
  [ -n "$ACTIVITY_STATE" ] || ACTIVITY_STATE="no-matching-activity-lines"
  LOGTAIL_OUT="$(adb_limited 20 logcat -d -t 200 2>&1)"
  LOGTAIL_RC=$?
  LOGTAIL="$(printf '%s\n' "$LOGTAIL_OUT" | grep -i -E 'fatal|exception|AndroidRuntime' | tail -n 12 | tr '\n' '|' | cut -c1-1500)"
  [ -n "$LOGTAIL" ] || LOGTAIL="no-fatal-lines"
  echo "::error::VERIFY phase=process-alive result=FAILED package=$PACKAGE pidof_exit=$PID_RC devices_exit=$DEVICE_RC devices=$DEVICE_STATE boot_exit=$BOOT_RC boot_completed=$BOOT_STATE activities_exit=$ACTIVITY_RC activity=$ACTIVITY_STATE logcat_exit=$LOGTAIL_RC logcat=$LOGTAIL"
  exit 1
fi
echo "::notice::VERIFY phase=process-alive result=OK package=$PACKAGE pid=$PID"
sleep 5
capture_screenshot screenshot-running emulator-shots/running.png
PID2=""
PID2_RC=1
for attempt in 1 2 3; do
  PID2_OUT="$(adb_limited 15 shell pidof "$PACKAGE" 2>/dev/null)"
  PID2_RC=$?
  PID2="$(printf '%s' "$PID2_OUT" | tr -d '\r')"
  if [ "$PID2_RC" -eq 0 ] && [ -n "$PID2" ]; then break; fi
  PID2=""
  if [ "$attempt" -lt 3 ]; then recover_adb; sleep 2; fi
done
if [ "$PID2_RC" -eq 0 ] && [ -n "$PID2" ]; then
  echo "::notice::VERIFY phase=still-alive-after-10s result=OK pid=$PID2"
else
  echo "::error::VERIFY phase=still-alive-after-10s result=FAILED adb_exit=$PID2_RC"
  exit 1
fi
# Capture the real Stream page of the installed candidate, not a Compose fixture.
# Fresh CI AVD has no user account or stream credentials. This does not assert
# live streaming or reference-image similarity.
STREAM_PAGE_OUT="$(adb_limited 30 shell am start -n "$PACKAGE/com.jubersaleem.mobilegamingstreamer.MainActivity" \
    --es com.jubersaleem.mobilegamingstreamer.extra.OPEN_PAGE STREAM 2>&1)"
STREAM_PAGE_RC=$?
if [ "$STREAM_PAGE_RC" -eq 0 ]; then
  echo "::notice::VERIFY phase=stream-page-intent result=SENT detail=$(echo "$STREAM_PAGE_OUT" | tr '\n' '|' | cut -c1-300)"
  sleep 3
  capture_screenshot screenshot-stream-page emulator-shots/stream-page.png
else
  echo "::warning::VERIFY phase=stream-page-intent result=UNAVAILABLE adb_exit=$STREAM_PAGE_RC detail=$(echo "$STREAM_PAGE_OUT" | tr '\n' '|' | cut -c1-300)"
fi
{
  echo "## Emulator install verification"
  echo "- APK: $(basename "$APK")"
  echo "- package: $PACKAGE"
  echo "- install: Success"
  echo "- launch: running (pid $PID)"
} >> "$GITHUB_STEP_SUMMARY"
echo "::notice::VERIFY phase=script-end result=OK"
