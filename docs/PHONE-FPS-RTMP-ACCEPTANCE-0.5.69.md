# Phone-only FPS and RTMP acceptance — 0.5.69 (80)

**Download:** [MobileGamingStreamer-0.5.69-debug.apk](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.69-debug.808/MobileGamingStreamer-0.5.69-debug.apk) — versionCode80,81842242bytes.

SHA256: `072b18550205a1f5bc39c6aae8e79187cd01c7e2803718a49c12df24054e70fe`
Source: `4f2c134926de4284f6957b53f9b70e61d2d554e6`, CI46845219020; signing certificateSHA256 `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.

Android build/tests/lint/package/emulator PASS. Physical FPS, YouTube failure response, receiver A/V and soak are **NOT DEVICE VERIFIED**. Do not treat the earlier0.5.68APK as this candidate.

## Install and collect

1. Download the versioned **debug** APK from the verified release link above. Install over the existing MGS debug app; do not uninstall it or the ordinary release app. Package: `com.jubersaleem.mobilegamingstreamer.debug`. Settings/accounts may differ from the release app. Never run both captures together.
2. Confirm the app build badge says **0.5.69**. Set the exact requested **1440×2560, 60fps**, bitrate and orientation; note them. No hidden quality downgrade is intended.
3. Diagnostics → Start recording. Use moving content, not only a static desktop. Run each test below for at least 60 seconds, then Stop recording → Save/Share JSON, giving it the test name. For a long session export consecutive ten-minute segments. Diagnostics remain off by default.
4. Share the JSON and approximate event times, plus YouTube's warning/time if shown. Do not share keys, ingest URLs, account screenshots or screen recordings containing private content. This export does not include pixels, endpoint strings or RTMP payloads.

## Required separate observations

| Test | Phone action | Expected observation / evidence |
|---|---|---|
| Moving ordinary capture | Scroll or use a visibly moving game for 2 minutes at 1440p60. | Compare 5s and 30s counts/rates/interval jitter at capture arrival, acquired/copied/published, Scene source/draw/post, encoder output and successful RTMP video writes. Configured60 is not measured60. |
| Moving Scene | Same source with photo/text/camera and an animated overlay; keep moving for 2 minutes. | Identify the **first measured boundary** below the incoming cadence. Report unavailable boundaries honestly, not as zero. |
| Static + animation | Hold screen static >15s while the Scene animation runs; then move again. | Static screen arrivals may stop legitimately; animation/output continues and source motion resumes. Do not interpret static screen alone as capture failure. |
| Orientation | Portrait→landscape→portrait three times slowly, including a Scene transition. | Correct composition and video continuity; no stale geometry, duplicate capture or hidden resolution change. |
| Audio-only/video starvation | If the reported freeze recurs, leave audio playing and keep recording for >15s. | Connected but video-stale destination becomes DEGRADED, including main/pill, not fabricated DISCONNECTED. Audio writes cannot conceal the video gap. Record any spontaneous recovery. |
| Invalid publish | Use a disposable test destination with intentionally invalid stream authorization; do not expose it in exported screenshots. | Rejection leads to FAILED or explicit bounded RECONNECTING, never stale LIVE. No infinite retry. Capture cleanup completes after final stop. |
| Server-ended publish | If your provider offers an explicit terminate/revoke-publisher operation, use it while live. Ending a YouTube broadcast may leave its RTMP socket open; record which action was used. | Actual terminal response/EOF/write failure causes failed/retrying destination state promptly. An insufficient-video warning without closure is not itself a socket failure. |
| Network outage/recovery | Temporarily disable networking, then restore; separately leave disabled until the retry budget expires. | Clear bounded recovery; no stale LIVE during outage, no infinite attempts, stop remains two-tap and releases resources. Old events cannot revive a stopped/restarted session. |
| Sibling isolation | With two permitted outputs, revoke/terminate only one destination. | Healthy sibling continues its own video/audio; failed leg doesn't tear down both. Independent cap remains2; compatible shared fan-out cap remains3. |
| Start/stop + revoke | Five start/stop cycles, quick restart during release, system screen-sharing revoke, then fresh authorization. | Explicit wait/refusal while releasing, no overlap/leaks, no reuse of invalid capture authorization. |
| Longer run | Thirty-minute moving Scene stream, exporting three consecutive segments. Use visible/audible sync markers at beginning/end. | Receiver movement, lip-sync and thermal trend separately recorded; compilation/local counters do not prove these. |

## Reading the evidence

- Transport `event` and retained `failure` distinguish publish accepted, fixed server rejection/closure/unpublish, read failure, write failure and disconnect. A read failure category does not pretend to be the exact private raw server message.
- `lastVideoMs`/`lastAudioMs`, per-media successful-write packets/bytes, rates/bitrate5/30 and config/keyframe-written flags are separate from encoded frames and upstream prewrite sender counters.
- `successful write` means the library's socket-write operation returned, **not** server ingest acceptance, receiver decode or playback. Audio/video packet rates are not interchangeable; video packets include codec configuration packets.
- The probe can distinguish ImageReader arrival from Scene source acceptance and composition/submission. Android producer/compositor FPS, acquireLatestImage replacement counts, internal codec surface consumption, shared RootEncoder internal EGL, receiver FPS and receiver A/V remain NOT MEASURED where not observable.
- Successful independent EGL presentation/submission is observable; a posted source texture is not proof that MediaCodec consumed it. Some boundaries are aliases of the same successful operation, not independent hardware probes.
- Sustained extremely low local bitrate or socket pressure may show DEGRADED without any server closure. A low-complexity static Scene can legitimately need few bits. Do not claim the threshold diagnoses YouTube's private health algorithm.
- A physically demonstrated 60fps fix requires a matching installed APK, a moving-source export identifying the first drop, and receiver evidence. This candidate has not yet established that result.
