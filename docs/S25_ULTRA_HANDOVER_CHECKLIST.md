# Samsung Galaxy S25 Ultra — Device and Receiver Handover Checklist

**Status: NOT EXECUTED.** No physical S25 Ultra or receiver-side test evidence is available in this workspace. This is a procedure and record sheet, not a pass report. Source review, JVM tests, Android build, emulator install, physical-device behavior, and receiver evidence are separate claims.

## Historical hosted-tested candidate evidence (not current-candidate or device evidence)

This record applies only to the exact historical source SHA below. It does not verify the current branch tip or the metered upload-preflight changes in this candidate.

- Source branch: `arena/5d8f3871-mobilegamingstreamer`
- Historical hosted-tested source SHA: `d9e86b7d160419f08c8ffcd17f5aedec65498a14` (candidate version `0.5.80`, versionCode `91`; no version bump)
- Hosted workflow run #902: [50097896909](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/50097896909)
- `release-build` job `154461390109` passed: Android unit-test step and executed-test gates, lint, `assembleRelease`, signer verification and packaging attestation. The exact current-run test count was not captured in available API evidence.
- Overall run #902 concluded `failure` because API 34 emulator job `154476979655` failed: APK install/identity and launch intent passed, but screenshot retries returned `no devices/emulators found`; PID retries and device-state diagnostics also found no connected emulator, and logcat timed out. No process-alive, screenshot, or script-complete evidence was recorded. **Emulator install-and-launch is NOT VERIFIED.** Bounded ADB retries ran but did not restore the device. Even an emulator pass will not prove S25 Ultra or receiver behavior.
- APK: `MobileGamingStreamer-0.5.80-release.apk`; package `com.jubersaleem.mobilegamingstreamer`; standalone size 68,044,291 bytes; SHA-256 `b52abd3b89a076b320aa535f56db5e8d52767ce2efb770f26cb5a53d44471daf` (workflow packaging annotation).
- Signer certificate SHA-256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`. `apksigner`, `zipalign`, package metadata, native-page inspection, and byte-equality checks passed.
- Direct GitHub Actions artifact: `MobileGamingStreamer-Arena-release.apk` (artifact ID `17139022225`, archive size 22,713,325 bytes; **not** the standalone APK size; 30-day retention). Support bundle artifact: `MobileGamingStreamer-Arena-release-bundle` (ID `17139711762`). Emulator boot diagnostics: artifact ID `17139581456`. Downloads from this sandbox failed with EOF; the optional workspace-copy step also did not create a local APK.
- Packaging warning to retain: one DEX is at 65,524/65,536 method references; five DEX files total 275,133 methods / 44,853 classes.
- No existing `v0.5.80` release was found; the workflow attached nothing and did not publish a release/tag.
- Earlier run #899 (`50063790094`) failed one stale Clay expectation; commit `05a451c` updated the light card/control expected mixes, and the full test step passed in runs #900, #901, and #902.

## Current branch candidate status

The metered upload-preflight changes on this branch have not been built into an APK/AAB, installed, or tested on an Android device or receiver. No artifact has been published from this candidate. The historical run, APK, and SHA above are not validation evidence for the current source; update this record only after a separate, explicitly authorized build/device qualification.

**Device/receiver gate remains open:** do not claim Smart Auto selection, S25 Ultra install/launch, BGMI streaming, receiver playback, audio sync, or sustained thermal performance until you collect the evidence below. Smart Auto's actual selection is authoritative; do not force target settings.

## Qualification guardrails

- Use the exact APK and source commit identified below; do not substitute an older artifact.
- **1440p60 and two destinations are qualification targets, not forced settings.** Start with Smart Auto and let it choose settings it considers sustainable. Record both the saved request and actual selected/output settings. Do not silently change the saved profile or override Smart Auto just to reach a target.
- If the app or device refuses a configuration, record the reason and continue at the accepted setting. A successful setter, local encoder counter, or UI “LIVE” label is not proof of receiver playback.
- Use private/test RTMP destinations and test keys. Never put stream keys, account tokens, or private ingest URLs into this record, screenshots, logs, or commits.
- Keep the original receiver recordings and logs. Do not trim or overwrite the raw evidence used for continuity, audio, resolution, or FPS conclusions.

## 1. Artifact identity and installation

Fill this from the successful Android workflow summary and downloaded artifact before installation.

| Field | Recorded value |
|---|---|
| Source branch | `arena/5d8f3871-mobilegamingstreamer` |
| Exact source commit SHA | `d9e86b7d160419f08c8ffcd17f5aedec65498a14` |
| `android-build.yml` run ID / URL | #902 / [50097896909](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/50097896909) |
| Variant (`release` recommended for this handover) | `release` |
| APK filename and byte size | `MobileGamingStreamer-0.5.80-release.apk`; 68,044,291 bytes (observed by emulator job downloading the exact artifact). Actions archive size is 22,713,325 bytes (not standalone APK size). |
| Package / application ID | `com.jubersaleem.mobilegamingstreamer` |
| `versionName` / `versionCode` | `0.5.80` / `91` |
| APK SHA-256 | `b52abd3b89a076b320aa535f56db5e8d52767ce2efb770f26cb5a53d44471daf` (workflow packaging annotation; not independently checked locally) |
| APK signer certificate SHA-256 | `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` |
| APK signature and zip-alignment checks | `apksigner` and `zipalign` passed in release-build job; packaging attestation passed. |
| Artifact download date (UTC) | |

1. Verify the workflow succeeded for the exact source SHA and that test execution, Android build, signing, packaging and APK metadata checks all passed. A JVM-only pass is not a substitute.
2. Download the direct APK artifact (or the APK in the support bundle) and compare its SHA-256 with the workflow summary before copying it to the phone.
3. On the S25 Ultra, install the APK using Android's package installer. If installation reports a signature or version conflict, record it; do not uninstall or downgrade reflexively. Confirm the installed package and version in Android Settings, then launch the app.
4. Record the Android version, One UI version, security patch, device model, available free storage, and whether the APK installed as an update or a separate debug app.

## 2. Test setup

| Field | Recorded value |
|---|---|
| Device model / Android / One UI | |
| App version and commit (from installed APK) | |
| Test date, local timezone, operator | |
| Network type / provider / Wi-Fi or mobile | |
| RTMP receiver(s) and recording method (redacted identifiers only) | |
| BGMI version and in-game display/frame settings | |
| Starting battery level / temperature | |
| Ambient conditions and case/accessory state | |

Prepare one and then two reachable test RTMP receivers. Confirm each receiver can save its **raw incoming stream** and provide its own timestamps, decoded resolution/FPS, dropped/duplicated-frame indicators, and audio observations. Keep clocks synchronized where possible. Do not use a production stream key.

## 3. Landscape BGMI run and Smart Auto selection

1. Start BGMI in landscape. Keep the app's requested output/profile settings unchanged unless the app itself explains a user-approved change.
2. Select Smart Auto. Before going live, record the saved request, the displayed selection, the reason/evidence label, and any destination count or concurrency note.
3. Start a **one-destination** RTMP stream. Confirm the receiver sees fresh moving video and audio; record its actual resolution and frame rate. Let the stream run for at least 10 minutes and retain the raw receiver recording.
4. Stop cleanly. Start a **two-destination** RTMP stream to two test receivers. First use compatible/shared settings if that is what the app selects. Only test independent profiles if the app accepts them and its own capability/admission checks allow them. Confirm each receiver independently sees video and audio; retain both raw recordings.
5. Do not force 1440p60 or two independent encoders. If Smart Auto selects a lower sustainable profile, or the second destination is refused, record the exact result and continue safely at that setting.

## 4. Audio modes

For each mode that the installed app exposes and the Android version permits, test at both one and two destinations where practical. Record the selected source/route and receiver-side result; local PCM/AAC counters alone are not receiver proof.

- Microphone only.
- Internal/game audio only (including any required Android capture consent or accessibility route).
- Microphone plus internal/game mix.
- Microphone mute/unmute while internal/game audio is active, where supported.
- Headset/Bluetooth or other route change, if part of the intended use case.

For every receiver, note whether speech/game audio is present, missing, duplicated, clipped, distorted, or observably out of sync. Keep the corresponding raw recording. If an audio mode cannot be enabled, record the OS/app refusal rather than implying it was tested.

## 5. Orientation and resolution changes

- Test landscape output first, then stop and start a new session using another orientation/resolution that the app exposes and accepts. Confirm actual receiver dimensions rather than relying on the preview or profile label.
- If an in-session orientation or resolution change is offered, exercise it once and record the transaction/result, actual output dimensions/FPS, and receiver continuity. If the app explicitly rejects the change (for example, to preserve orientation or because live replacement is unsupported), record that exact refusal and verify the saved profile was not silently rewritten.
- Do not change Android display orientation or force a profile solely to make a test pass. Record the game orientation, requested profile, selected profile, and receiver-observed profile separately.

## 6. Destination failure and reconnect isolation

With two destinations live and both receivers recording:

1. Stop or block receiver A. Record when A fails, the app's per-destination status/reason, and whether receiver B continues without a new outage.
2. Restore A. Record reconnect time and the first fresh receiver-observed video/audio after reconnect. Keep both recordings across the interruption.
3. Repeat by stopping/blocking receiver B while A is healthy.
4. A sibling stopping, freezing, losing audio, or being reported live while its receiver has no fresh stream is a failure to document—not a successful isolation result.

## 7. Minimum 60-minute soak

Run BGMI in landscape for **at least 60 continuous minutes** on the longest safe, accepted one- and two-destination configurations. A 1440p60/two-destination run is a target only if Smart Auto and the device accept it; do not force it. Record profile changes/recovery events and any interruptions. Save the raw receiver recording(s) from before start through the end, plus receiver logs and a redacted app diagnostic export.

Record a row at start, every five minutes, every quality/adaptation/reconnect event, and at stop:

| Elapsed | Destinations actually receiving | Requested / Smart Auto selection | Receiver resolution / FPS per destination | Captured FPS | Encoded FPS | Drops / duplicates / freezes | Thermal status / temperature | Free memory | Battery % / temperature | Network type / RTT / loss / up-down estimate | Audio / receiver notes |
|---:|---:|---|---|---:|---:|---|---|---:|---|---|---|
| 0 min | | | | | | | | | | | |
| 5 min | | | | | | | | | | | |
| 10 min | | | | | | | | | | | |
| 15 min | | | | | | | | | | | |
| 20 min | | | | | | | | | | | |
| 25 min | | | | | | | | | | | |
| 30 min | | | | | | | | | | | |
| 35 min | | | | | | | | | | | |
| 40 min | | | | | | | | | | | |
| 45 min | | | | | | | | | | | |
| 50 min | | | | | | | | | | | |
| 55 min | | | | | | | | | | | |
| 60 min or later | | | | | | | | | | | |

## 8. Evidence retained and outcome

| Evidence | Path / filename / receiver reference (redact credentials) |
|---|---|
| Original APK and SHA-256 | |
| Raw receiver recording — destination A | |
| Raw receiver recording — destination B | |
| Receiver logs / decoded stream metadata | |
| Redacted Android logcat / app diagnostics | |
| Measurement sheet / operator notes | |

**Outcome:** ☐ PASS (only for the tested configuration and duration) · ☐ FAIL · ☐ BLOCKED · ☐ NOT RUN

**Actual result and deviations:**



**Open issues / next run:**



A pass applies only to the exact device, build, settings, destination count, network and duration recorded above. It does not certify other phones, configurations, longer sessions, platform availability, or receiver behavior not covered by retained evidence.
