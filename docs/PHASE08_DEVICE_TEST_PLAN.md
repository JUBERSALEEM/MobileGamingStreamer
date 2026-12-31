# Phase 08 — device test plan (NOT EXECUTED HERE)

This document is a physical-device test plan, not a result. No physical
device session or receiver-side evidence is available here. Every device pass
condition below remains **NOT VERIFIED** until measured on the listed hardware.
The selected pure-Kotlin JVM harness pins workload-accounting/admission/isolation
contracts; it does not prove a real stream. Hosted Android build and emulator
results are recorded separately in `docs/PHASE_COMPLETION_LEDGER.md` and
`docs/PHASE10_ANDROID_INTEGRATION.md`.

**Smart Auto guardrail:** record the requested profile and Smart Auto's actual
selection separately. Smart Auto's actual selection is authoritative; profile,
resolution, FPS, and destination-count targets below are conditional test goals,
not settings to force. If the app/device steps down or refuses a configuration,
record the reason and continue with the accepted configuration.

**Source/wiring snapshot:** the classic path, dual preflight, and
`DualOutputEngine.startLocked` pass the policy bound from
`CustomDestinationPolicy.MAX_DESTINATIONS` into `SessionAdmission`. Other
capacity evidence (`encodedPixelsPerSecond`, uplink budgets/measurements,
encoder-group limits, qualified configurations, and safety when unreadable)
remains null/UNKNOWN unless a caller supplies real evidence; the pre-start path
projects aggregate configured work but does not fabricate a measured budget.
Live secondary/extra joins use the identity-fenced `JoinReservationRegistry`
across validation and commit, with release on success/failure/cancel/rollback/
removal/shutdown. The selected JVM harness is 974 tests / 123 classes; hosted Android build status
for the tested `0.5.80` candidate is in the linked ledger. Run #902 exercised the bounded ADB
reconnect/diagnostic changes, but the emulator became unavailable; all device and receiver behavior
below remains **NOT VERIFIED**.

| Device class | Target device (reference) | Role |
|---|---|---|
| Flagship (reference) | Samsung Galaxy S25 Ultra (Android 15) | Multistream 1080p60 + 720p60, join/leave/replacement, ≥60 min soak |
| Mid-range | Samsung Galaxy A55-class | Conservative 1080p30/1440p30 admission, thermal cap path |
| Low-end | 4 GB-class, budget or older-flagship | 720p30 path, honest UNKNOWN, bounded queues |

## 1. Shared GPU frame production (C2)

1. If Smart Auto and the device accept two destinations with compatible
   profiles, verify that the source texture is latched **once per frame**
   (the engine's single `updateTexImage`), preview drawing is shared, and no
   extra per-destination `updateTexImage` happens. Do not force a profile or
   destination count; record any refusal/step-down. **NOT VERIFIED** — device counters.
2. Confirm no CPU frame copy, `ImageReader`, or per-output `Bitmap` exists in
   the shared path. The exact candidate compiled in hosted run #902; this
   runtime-path behavior remains **NOT VERIFIED** on a device.
3. Only if Smart Auto and the device admit the requested configuration, assess
   whether two destinations at the selected high-resolution/FPS profile affect
   a third compatible destination. `1440p60` + `720p30` are examples/targets,
   not forced settings. **NOT VERIFIED**.

## 2. Encoder-group architecture (C3)

1. Confirm two identical profiles share one codec (one `MediaCodec` per group,
   not per destination). **NOT VERIFIED** — codec counters on device.
2. Only if the app/device accepts distinct profiles under its selected mode,
   confirm incompatible outputs (e.g. 1080p60 + 720p30) run independent codecs
   and failure in one does not touch the other. Do not force a profile; record
   refusal/step-down instead. **NOT VERIFIED**.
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
