# Phase 08 — device test plan (NOT EXECUTED HERE)

No physical device, emulator, `adb`, or capture session was available in this
environment. Every pass condition below is **NOT VERIFIED** until someone
executes it on the listed hardware and reports real measurements. Do not turn
"the JVM harness is green" into a device claim: the harness pins pure-component
semantics (workload accounting, admission, isolation, transactions) and says
nothing about a real stream on a phone.

**Current wiring state (this commit):** the three startup-admission call sites
(`RtmpBroadcastService` classic + dual preflight, `DualOutputEngine.startLocked`)
now pass an honest `SessionAdmission.CapacityContext(maxDestinations = 8)`;
remaining capacity axes (encoded pixels, uplink, groups, measured uplink, qualified
config keys) are NOT bound — they stay null/UNKNOWN by design. Live joins
(secondary + extra outputs) now hold an identity-fenced in-flight reservation
(`JoinReservationRegistry`) held across the join and released on
success/failure/cancel/rollback/removal/shutdown. This is **JVM-verified only**
— the harness compiles and passes 769 tests, 0 failures — **Android is NOT
compiled here**, so every service-path behavior below remains **NOT VERIFIED**.

| Device class | Target device (reference) | Role |
|---|---|---|
| Flagship (reference) | Samsung Galaxy S25 Ultra (Android 15) | Multistream 1080p60 + 720p60, join/leave/replacement, ≥60 min soak |
| Mid-range | Samsung Galaxy A55-class | Conservative 1080p30/1440p30 admission, thermal cap path |
| Low-end | 4 GB-class, budget or older-flagship | 720p30 path, honest UNKNOWN, bounded queues |

## 1. Shared GPU frame production (C2)

1. Start a 2-destination session with identical profiles (one group). Verify
   that the source texture is latched **once per frame** (the engine's
   single `updateTexImage`), that preview drawing is shared, and that no
   extra per-destination `updateTexImage` happens. **NOT VERIFIED** — device counters.
2. Confirm no CPU frame copy, `ImageReader`, or per-output `Bitmap` exists in
   the shared path. **NOT VERIFIED** (Android glue is not compiled here).
3. Confirm 2-destination mode at 1440p60 does not degrade a 3rd 720p30
   destination sharing a compatible group. **NOT VERIFIED**.

## 2. Encoder-group architecture (C3)

1. Confirm two identical profiles share one codec (one `MediaCodec` per group,
   not per destination). **NOT VERIFIED** — codec counters on device.
2. Confirm two incompatible profiles (e.g. 1080p60 + 720p30) run independent
   codecs, with a failure in one not touching the other. **NOT VERIFIED**.
3. Confirm group replacement (resolution/fps/codec change) re-verifies
   membership and downstream media before committing. **NOT VERIFIED**.

## 3. Aggregate workload accounting (C4)

1. Verify the session summary reports configured vs. measured pixel rate
   honestly and that a degraded or unmeasured destination produces no
   fabricated measured total. **NOT VERIFIED** — requires the engine to be
   live with real `RuntimeWorkloadEvidence`/`EncoderOutputEvidence`. The
   JVM-verified `WorkloadSummaryBuilder` (`buildSummary`) is wired to
   `DualOutputEngine.workloadSummary()`; the live summary is preferential over
   the configured-only fallback when a dual engine is live — but on device the
   live path must be observed end-to-end (joined-group measured window, exact
   joined-encoder identity, source-identity window timestamps).
2. Verify the join/leave/profile-change/recovery paths recalculate rather
   than accumulate. **NOT VERIFIED** on device.

## 4. Intelligent admission (C5)

1. Verify a proposed destination is never presented as runtime-proven when
   the session is unmeasured. **NOT VERIFIED** — requires live ASI evidence.
   The JVM-verified `SessionAdmission` runs this pre-start through the same
   `AdmissionDecision` path with a batch projection and can never produce a
   verified claim (it has no evidence).
2. Verify a thermal-refused destination is temporarily refused (never
   silently lowered). **NOT VERIFIED** on device.
3. Verify the suggested alternative (e.g. 60→30) is a suggestion, not a
   silent rewrite of the saved profile. **NOT VERIFIED** on device.
4. Verify the pre-start `SessionStartGate` reservation prevents two
   concurrent session starts from over-allocating (one session in flight at
   a time). **NOT VERIFIED** on device — the JVM-verified semantics cover the
   ordering contract, not the service-code call site.
5. **NEW (pass 3):** verify the dual-path preflight actually refuses before any
   allocation in a real engine session ( refused session must not create
   `MediaProjection`, `Surface`, `MediaCodec`, or `RtmpClient`) and names the
   reason; verify the classic path preflight refuses before `MultiRtmpStream(`
   construction. **NOT VERIFIED** — requires a live device session.
6. **NEW (pass 3):** verify a refused secondary output fails loudly without
   tearing down the healthy primary; verify a refused extra output leaves
   siblings on their sockets and registers nothing. **NOT VERIFIED** —
   service behavior on a live engine; the JVM-verified `SessionAdmission` /
   `SessionStartGate` semantics pin the contract, not the service call site.
7. **NEW (pass 3):** verify the duplicate-destination-id refusal fires before
   validation and names the duplicated ids on a real session. **NOT VERIFIED**.

## 5. Per-destination isolation (C6)

1. Confirm a slow or dead socket in one destination never stalls healthy
   rendering or the sibling socket (bounded mailbox, explicit backpressure).
   **NOT VERIFIED** on device — socket-level backpressure is device-only.
2. Confirm a single transport failure is reported per destination and never
   terminates the sibling. **NOT VERIFIED** on device.
3. Confirm an encoder failure in one destination does not fail siblings.

   **NOT VERIFIED** on device.

## 6. Audio fan-out/sync (C7)

1. Confirm one AAC stream is shared across destinations and that every
   connected destination receives the same access units. **NOT VERIFIED**.
2. Confirm A/V sync is preserved across bitrate/reconnect/replacement.
   **NOT VERIFIED** — requires the AAC/video timestamp machinery on device.

## 7. Concurrent transactions (C8)

1. Verify add/remove/profile-change/recovery/reconnect/shutdown/thermal
   transactions obey one-generation-per-transaction with no stale-callback
   mutation and no duplicate in-flight transactions. **NOT VERIFIED**.
2. Confirm every transaction terminates with a verifiable outcome or a safe
   refusal. **NOT VERIFIED** on device.

## 8. Smart Auto + recovery integration (C9)

1. Confirm a single degraded destination is not used to force a global FPS
   step-down of the healthy sibling groups. **NOT VERIFIED** on device.
2. Confirm a recovered destination is welcomed again only after
   downstream-verified evidence. **NOT VERIFIED** on device.
3. Confirm thermal/memory controls stay authoritative. **NOT VERIFIED**.

## 9. Low-end priority (C10)

1. On a 4 GB-class device, confirm preview/overlay/chat/dashboard are reduced
   before stream quality is. **NOT VERIFIED**.
2. Confirm sustainable output over a temporary FPS spike is preferred.
   **NOT VERIFIED**.
3. Confirm bounded queues/caches hold on a large fan-out. **NOT VERIFIED**.

## 10. Over-60-minute soak

Run a ≥60-minute multistream soak at 1080p30/60 on each device class.
Record: capture health, encoder health, per-destination socket health,
thermal state, UI/overlay responsiveness, video/audio drift. **NOT VERIFIED**
— never claimed by this documentation.
