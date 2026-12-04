> Superseded candidate status: the latest implemented and CI-qualified runtime is `c731748ac012f390d0ac2e5639acf93f30ff1287`. See [CONSOLIDATED-PERFORMANCE-ENGINEERING.md](CONSOLIDATED-PERFORMANCE-ENGINEERING.md) for the new APK/hash, eight mandatory native results, source audit and remaining physical gates. The older evidence below remains historical, not evidence for the latest source.

# Deep streaming mission — delivery status

**Latest bounded stabilization candidate:** [MASTER-STABILIZATION-PROGRESS.md](MASTER-STABILIZATION-PROGRESS.md), source `3d7f98f`, exact CI [47181790176 SUCCESS](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47181790176), APK artifact `15764561430`. Fixes projection-content size authority and requires seven mandatory native test identities. Full architecture/performance mission remains **PARTIALLY VERIFIED / NOT RELEASE APPROVED**; capture recovery and GPU/encoded-workload thermal engineering remain incomplete, physical/endurance gates BLOCKED. Older follow-ups below remain historical.

**Latest preview/thermal follow-up:** [PREVIEW-FRAME-PACING-FOLLOWUP.md](PREVIEW-FRAME-PACING-FOLLOWUP.md), sourceada42be, CI47148127962PASS, new APK artifact15747073371. The immutable capture-repair checkpoint below is retained as historical delivery, not the newest APK. Physical performance acceptance still PENDING.

**PARTIAL / physical acceptance PENDING.** Verified installable engineering candidate delivered; original Samsung incident equivalence and the full performance mission are NOT declared complete.

## A. Repository identity

- Branch `arena/335c0c6e-mobilegamingstreamer`; starting clean commit `446340c0bcc566c7da5feba15a63866a4ac5d1e9`.
- Exact APK/instrumentation source **2d2dcb8591e34625362bd8024e6982d36b2fed9b**. Later commits only read-only evidence workflow and reports. Final documentation checkpoint identified by branch git log and delivery response; do not confuse it with immutable APK source.
- Ordinary commits/pushes only to existing active branch. No reset/clean/force/rebase/switch, no previous report/key/history removal. Prior root DELIVERY-STATUS.md and tracked debug-signing key have zero diff against mission start.
- Changed paths and chronological commit ledger under evidence/. Pre-final-doc checkpoint ledgers intentionally avoid a self-referential commit hash. Final response records clean-tree/remote equality after push.

## B. Regression findings

Recorded user-known-good0.5.75 source592cefa versus0.5.76 source7cdba51 have identical capture-engine SHA. First tracked introduction of pending-flag/deadline hazards is fa2adbc (verified parent diff), already ancestor of the recorded baseline; no truthful first PHONE manifestation/regression commit established. Recent EGL worker/grouping changes postdate original incident; retain rather than blindly revert.

Confirmed source hazards:
1. Resize erased pending frame notification although draining pending native buffers still required. Real-orientation failing trace had19arrivals/18acquisitions before applied resize, valid/visible surface, then no acquired frame. Correction retains availability, records boundary and permits old-buffer drain without freshness acceptance. Following exact-source native stress24rotations passed. High confidence code hazard corrected; not proven sole cause of original phone incident.
2. Every resize renewed first-frame deadline; early continue could starve evaluation under a resize flood. Fixed by persistent outstanding freshness deadline and acquisition/deadline evaluation on every iteration; unchanged10s interval.
3. Zero retry attempts referred to transport reconnect policy; capture failure is terminal and requires legitimate user restart. Diagnostics state this scope, not a fictional automatic capture recovery.

False failure explicitly rejected: synthetic fallback dimensions were superseded by Android15 content bounds while frames were successfully acquired. Native stimulus corrected to real rotations, preserving strict deadline/acquisition assertions and exact fallback-size requirements on older Android. Landscape SystemUI consent fixture now scrolls actual permission dialog to real confirmation button; no consent bypass.

## C. Engineering changes

- Capture/resize: pending-buffer drain versus fresh-acceptance separation, atomic callback sequence/pending publication, monotonic size-generation/requester/acquisition diagnostics, durable deadline.
- EGL/multi-stream/codec/audio architecture: retained existing bounded fenced workers, compatible encoder groups, independent destination generations and audio clock. No new encoding path/quality reduction or broad rewrite. GPU-wide hangs remain outside per-worker isolation guarantee.
- Recovery: no reused projection token, second VD, watchdog suppression, duplicate black frames or invented attempts. Invalid capture ends shared source with accurate source diagnostics; normal restart requires user consent where Android requires it.
- Frame pacing/thermal: no new FPS/bitrate/resolution reduction, thermal tuning or low-overhead claim. Existing speculative-depth hysteresis retained; no device benefit asserted.

## D. Exact APK and verification

[Download installable debug artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47132165079/artifacts/15739775419)

Extract **`candidate-evidence/MobileGamingStreamer-0.5.77-debug-2d2dcb8591e3-debug.apk`** (or identical `app/build/outputs/apk/debug/app-debug.apk`). Do NOT install androidTest APK as the app. GitHub sign-in may be required. Artifact-only; no release created.

- Version **0.5.77-debug / code88**, package **com.jubersaleem.mobilegamingstreamer.debug**.
- APK SHA256 **c9618c24902f805050ae00f471f4cc6845bc9689787d3967f798b8918d61dde3**.
- Exact source tree `3c54412b2fd2c11292efdf4b49aec3902d9cba31`; binary manifest/signature independently recovered in read-only CI47136094464.
- APK v2 signature verified; signer certificate SHA256 **9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b**; existing debug signer unchanged.
- CI [47132165079 SUCCESS](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47132165079), JDK17 / Gradle8.13; runner build-start timestamp `2026-12-03T14:54:49Z` preserved verbatim, not an inferred session date.
- PASS compile/package/signature/package identity, full app2780/0/0/0, scene231/0/0/0, RTMP67/0/0/0, chat20iterations80tests0fail0skip, lint. Emulator install, launch Status:ok and live PID PASS. Native7PASS/0FAIL/3hardware-capacity assumption skips;24real capture rotations tested.
- Local107focusedPASS,214pipelinePASS separate/overlapping. Exact scoped subsystem counts and failures/retries in TEST-AND-VERIFICATION-RESULTS.md.

## E. Remaining issues and acceptance

Physical S25 Ultra tests PENDING; no device available to agent. Need exact incident binary and redacted report to correlate phone cause. No measured physical CPU/GPU/thermal/memory growth/pacing/AV/receiver/endurance, no sustained profile verified, no universal1440p60 promise. Hardware codec concurrency tests skipped on emulator, not passed. Context loss/native driver hang/repeated fresh-consent recreation/real network partial failures not comprehensively certified. Full definition of done is therefore NOT met despite verified APK and corrected automated boundary. See DEVICE-TESTING-GUIDE.md and REMAINING-LIMITATIONS.md. Preserve existing settings; do not uninstall/clear data merely to test this same-signed debug candidate.
