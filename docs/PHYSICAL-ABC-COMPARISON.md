# Physical A/B/C comparison gate

## Status and sources

**Physical execution BLOCKED:** this agent workspace has no adb executable, exposed USB Android device, game workload or controlled receiver. No physical sessions have run. No performance correction is authorized by the evidence so far. Original diagnostic commit and instrumentation remain intact; no rendering changes are made here.

| Build | Exact source | APK configuration | Runtime configuration |
|---|---|---|---|
| A | c89d978374b6d5eb01a917b72a05fe5fa557a606 | unmodified release, previous architecture | No probe exists; external trace/receiver tools only |
| B | 68ae50e6798ef81dcd89532b50689a0b7ad96749 | unmodified release, current Scene | `pipeline-probe disable`; verify disabled before and after |
| C | same as B | **same APK file/hash as B** | `pipeline-probe enable`; verify enabled throughout |

B/C intentionally differ only by runtime probe switch. Disabled instrumentation still has resource bookkeeping and disabled-call overhead; a B/C comparison isolates enabled sampling, not all instrumentation overhead relative to pre-probe code. C is NOT a fixed build. A is not silently replaced if its original dependency/compiler configuration fails. The workflow `physical-comparison-builds.yml` exports each exact tree using git archive, builds without edits, records source/tree/workflow identities, APK SHA256, signer, badging and build log. It never publishes/overwrites releases. Artifacts expire after 30 days; retain evidence externally. APK hashes must come from actual bytes, never source hashes.

## Execution prerequisites (operator required)

Use an ADB-connected physical phone and a separate controlled RTMP receiver with packet/decode/render instrumentation. Record device model/SoC/RAM, Android/build/security patch, display refresh, game/version/replay, app settings, power mode, battery level, ambient temperature, case, charging state, starting thermal status, audio route, receiver hardware/software/version, player buffering, Wi-Fi/AP/router/link, server region and destination count. Do not record stream keys, account tokens, raw logcat or unredacted URLs.

1. Download both attested APKs, verify `sha256sum -c SHA256SUMS`, signer and badging. Record workflow/run IDs. Save per-APK source.txt, SHA256SUMS and build log beside results. Pull the installed base APK and hash it if permitted (`adb shell pm path com.jubersaleem.mobilegamingstreamer`, then `adb pull` returned base path); compare hash to intended artifact. Installation success/version string alone cannot establish identity.
2. Preserve user settings/account state securely before installation. A version 66 cannot normally upgrade installed version 78. Do not silently uninstall/clear data; obtain operator consent for destructive reset or use a dedicated test phone/profile. Do not change applicationId/signing to get around this: it changes comparability. Re-enter identical settings after any reset. No production account credentials in result files.
3. Use a deterministic game replay/camera motion, with a visible frame counter/timecode when available. Use a common scene supported by A and current (e.g. screen-only), matching screen framing. For complex scenes, recreate equivalent layers/effects exactly and record unsupported-baseline differences as confounders. Never imply an old scene implementation is identical to the new one.
4. Explicitly select identical resolution, FPS, AVC/HEVC profile/level, bitrate, bitrate mode, keyframe interval, audio mode/rate/channels/bitrate and orientation. Disable Auto/adaptive selection or record all actual changes. Verify actual codec output and receiver dimensions/PTS/GOP, not only UI settings. Record selected codec name (hardware/software).
5. Warm up 60 seconds separately, then measure 600 seconds of the same replay segment. Capture start/stop markers on host monotonic time and receiver time, with a shared visual/audio clap marker for offset. Cool to the same starting thermal band between runs. Alternate/randomize A/B/C order, repeat at least three times when practical. Retain runs that fail: distinguish failed/partial from complete. Never blend restarts into one session.
6. Run a paired tools-off control to quantify external tracing/receiver overhead. Keep external tools identical across A/B/C; only C enables the in-process probe. Missing stage data is `unavailable`, not zero.

## Runtime diagnostic control

After service starts and capture consent is granted normally:

```sh
PKG=com.jubersaleem.mobilegamingstreamer
SERVICE=$PKG/com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService
# B: explicit disabled state, same APK as C
adb shell dumpsys activity service "$SERVICE" pipeline-probe disable
# Save the returned enabled=false assertion with the session evidence.
# C: enables/reset collection and disables it in finally (600 seconds).
python3 scripts/collect_video_pipeline_probe.py --package "$PKG" --seconds 600 --output results/C-run1-pipeline.txt
# Verify disabled after C, and before/after B. Never enable this for B.
adb shell dumpsys activity service "$SERVICE" pipeline-probe
```

`results/` is a local/private operator folder, not for committing raw device traces. The collector does not support A and must fail there, not report zero. B's external metrics are required even though its internal rings are off. C's five-second rings are sampled windows: polling gaps can omit events; summed windows are not an exact whole-session counter. Keep timestamps and flag gaps/truncation. Current probe reports avg/P95/max only; P50/P99 are unavailable unless derived from independent raw trace instrumentation. Do not calculate whole-session P95 by averaging window P95 values.

## Required observation plan and results table

Populate each cell with value, units, sample count/window and evidence path; use `unavailable(reason)` where needed. All entries below remain **not measured** until physical execution.

| Stage / metric | A | B | C | Observation / limitations |
|---|---|---|---|---|
| VirtualDisplay produced FPS/drops | not measured | not measured | not measured | Perfetto SurfaceFlinger/BufferQueue producer trace, if exposed; acquire callbacks are NOT production |
| ImageReader acquire FPS/cost/drops | not measured | not measured | not measured | A direct route: N/A if verified; C CAPTURE_ACQUIRE; acquireLatestImage internal replacement count unavailable |
| Bitmap copy latency/allocation | not measured | not measured | not measured | C CAPTURE_COPY; A direct route may be N/A; sampled explicit bytes are not total allocation |
| Registry publication FPS/cost | not measured | not measured | not measured | C CAPTURE_PUBLISH measures callback; no proof of consumption |
| Composition FPS / P50/P95/P99/max | not measured | not measured | not measured | C SCENE_DRAW; external trace for A/B and percentiles missing in probe |
| Frame age / staleness | not measured | not measured | not measured | C shared source tick age; per-output end-to-end age still unavailable |
| RootEncoder GL/surface submit | not measured | not measured | not measured | C shared SOURCE_POST is source only; library internal GL requires Perfetto/instrumentation |
| Actual encoder input FPS/blocking | not measured | not measured | not measured | C independent EGL swaps; shared consumption not observable in current probe |
| Texture upload latency | not measured | not measured | not measured | C independent TEXTURE_UPLOAD; driver completion may be asynchronous |
| Encoded video FPS/PTS/GOP | not measured | not measured | not measured | C ENCODED_VIDEO per lane; receiver/codec trace for A/B |
| RTMP enqueue/drop/queue | not measured | not measured | not measured | C enqueue/withheld/drop and shared counters; enqueue is NOT socket transmission |
| RTMP wire throughput/stalls | not measured | not measured | not measured | receiver ingress/controlled network counters with timestamps |
| Receiver decoded FPS/drops | not measured | not measured | not measured | decode frame timestamps/counters, separate from player refresh |
| Receiver rendered FPS/stall duration | not measured | not measured | not measured | player rendered/dropped counters or external video analysis; ffprobe packet FPS alone is insufficient |
| CPU process/system / memory PSS/RSS | not measured | not measured | not measured | same low-frequency host sampling/Perfetto on each run |
| GC pause P50/P95/P99/max | not measured | not measured | not measured | ART trace; cumulative gc-time delta is not a pause percentile |
| Thermal status/frequency throttling | not measured | not measured | not measured | thermalservice + scheduler/frequency trace, permissions permitting |
| Audio/video drift, start/end offset | not measured | not measured | not measured | receiver common-clock PTS plus clap/timecode; compare relative offset change, not unrelated timestamp epochs |
| Stage drops/queues/wall blocking | not measured | not measured | not measured | report each observable stage separately; undocumented losses unavailable |

Perfetto trace permissions/data sources vary by device: establish BufferQueue, scheduler, CPU/GPU frequency, memory, ART and codec availability before the timed run. Record unavailable sources. Avoid device screenrecord during performance runs: it adds a competing encoder. Receiver recordings and traces may contain personal/game/account data; keep private and redact before sharing.

## Route / workload matrix

For each A/B/C, repeat 600-second runs (and repeats when practical) for 1, 2 and 3 destinations **only when the selected source supports that topology**. Record destination ID (nonsecret), shared/independent route, scene assignment, encoder count, per-output codec/profile/orientation and actual output size. Do not label three requested destinations as three live destinations without receiver evidence. Unsupported counts/routes are `unsupported`, not pass/fail or zero FPS. Mixed landscape/portrait and per-output effects belong to independent-route comparisons; do not pool their costs with shared output. After matched screen-only tests, add multilayer/effects, portrait, rotation and start-stop-restart runs. Record every deviation from matched baseline.

## Diagnosis and authorization rule

Find the earliest observable stage with a reproducible degradation beyond repeat-to-repeat variation; predeclare materiality (suggested >10% sustained throughput loss or doubling of P95 stage latency, with 3 repeat agreement). This threshold is triage, not proof. Check upstream cadence and downstream backpressure before assigning causality: a blocked compositor can be a symptom of a saturated encoder, not its cause.

- Capture: lower producer/acquire rate with downstream spare capacity; distinguish game/display cadence from capture loss.
- CPU composition: timely capture but sustained expensive draw CPU and input starvation, without downstream blocking.
- Memory/GC: pause/allocation correlation repeated in trace; total allocated bytes alone is insufficient.
- GPU upload: CPU/driver upload or GPU completion cost correlates with missed deadlines; wall upload call alone may not show GPU work.
- Encoder: timely submissions but codec output deficit or swap blocking with codec saturation.
- Network/receiver: timely encoded output but growing transport queue/wire stalls, or timely ingress but decode/render stalls.
- A/V clocks: regular frame cadence with timestamp discontinuity/drift or playback pacing mismatch; compare audio modes separately without silently altering main test.

A vs B compares a historical bundle of audio/video/settings changes, not just 82a73af. Even if B is slower, attribution specifically to 82a73af requires stage evidence and potentially a subsequently authorized controlled boundary experiment. B vs C measures enabled probe perturbation. If evidence remains ambiguous, report uncertainty and the missing trace rather than propose a speculative rewrite.

Only after attribution: propose the smallest correction, list affected lifetime/ownership/clock contracts, preserve Scene Screen Share, independent destination settings and multistream, and define unit/native tests plus the same physical rerun. Obtain approval for a major pipeline replacement. Regression risks include color/stride, frame ownership, rotation/framing, encoder timestamps, teardown/restart, audio synchronization and independent scheduling. No fix is claimed until corrected physical/receiver results pass this protocol.

## Prepared APK results

Pinned build run [46821152616](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46821152616) completed **SUCCESS** for both exact exported source trees. Both assembled unmodified release source with JDK 17 / Gradle 8.13; APK signature verification and badging extraction succeeded. Source attestations, build logs, signer/badging details, output metadata and checksums accompany each artifact. These jobs assemble and attest; they do not execute physical sessions or replace the earlier unit/native verification.

| Build | Source commit | Source tree | APK file | APK SHA-256 |
|---|---|---|---|---|
| A | c89d978374b6d5eb01a917b72a05fe5fa557a606 | 80fc11d7cdc6b9829d0fb26fa212c5e0afb32e48 | A-known-good.apk | 7d761e02ce096c6b97847eae45431101d6c6ab41c4849524a261a24f61773edb |
| B (probe off) | 68ae50e6798ef81dcd89532b50689a0b7ad96749 | 252e36770af39a3718ce095de71d898bca05d54b | BC-scene.apk | b411073967e84b06ca1f5f43ee754e273d40e71902aed3d730640b6eec0054e5 |
| C (probe on) | identical to B | identical to B | same BC-scene.apk | b411073967e84b06ca1f5f43ee754e273d40e71902aed3d730640b6eec0054e5 |

Artifact inventory:
- [A: physical-comparison-A-known-good](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46821152616/artifacts/15574614498)
- [B/C: physical-comparison-BC-scene](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46821152616/artifacts/15576325221)

GitHub artifact downloads package the APK and attestation files together; they are not direct standalone-APK URLs. No new public release or baseline substitution was made. Use these exact new hashes for this experiment, not hashes from previous builds with the same version name. Build outputs need not be byte-reproducible across runs, which is why the APK-byte attestation is retained.

Physical status remains **NOT EXECUTED** for A, B and C: all device/test-condition fields and measured stage values are unknown. Diagnosis confidence is **not established**; the first degraded stage cannot be selected. Proposed correction: **none justified yet**. Next gate requires an operator with the same physical phone, deterministic game workload and controlled receiver to execute the runbook and return the private/redacted measurement records. `physical-comparison-session.template.json` provides a per-run manifest. No architecture replacement is requested or authorized by these build results.
