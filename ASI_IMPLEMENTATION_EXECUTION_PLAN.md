# ASI and Smart Auto — implementation execution plan

Starting branch `arena/f7ea7429-mobilegamingstreamer`; starting candidate `963108eaaae689831d4b30db97a6af69f6ad0301` (verified against remote). This is the single execution ledger for this assignment. A phase is not complete merely because a policy or test exists. Each phase records runtime integration, local evidence, review, blockers and its commit; a commit cannot contain its own hash, so record the preceding phase's SHA in the next ledger update and use Git history for the latest.

## Rules and evidence

- Trace observe → diagnose → decide → apply → verify → adapt → recover, including teardown and stale-session paths. Distinguish target submission, setter return, codec output, socket transmission and receiver playback.
- Preserve existing destinations, manual controls, permissions and external contracts. Unknown/stale evidence is not positive proof. Do not invent temperatures, CPU/GPU or network capacity.
- Focused local checks and independent diff/caller review in each phase. Commit and push coherent completed work on the current branch, verify remote SHA; never commit PNGs, generated artifacts, secrets or private captures. Follow automatic push-trigger behavior as configured. **No full CI or emulator dispatch between implementation phases.**
- Android SDK/Gradle/adb/emulator and `/dev/kvm` were absent locally at start. Pure JVM and Python tests are not Android runtime verification. CI and external services may fail independently. Physical-device and receiver acceptance are separate.
- Phases can advance on independent work when a concrete external blocker prevents verification; record the requirement as blocked, not completed. Final acceptance requires genuine completion and evidence, not just a populated ledger.

## Phases and assigned scope

### 1. Session authority and safety foundations — IN PROGRESS
Establish ownership and conflict precedence across shared and independent streams, command identity/session retirement, current observation freshness (including unknown memory), serialization, acknowledgement and failure reporting. Examine competing FPS, preview, bitrate, recovery and manual controls; avoid holding coordinator locks across unbounded Android work where safely possible. Exercise stale, superseded and teardown paths. Review the existing counter/command evidence for correctness. Acceptance: real callers use the authority, unsafe increases are rejected with explicit reasons, and no setter return is represented as an observed effect.

### 2. Capture, projection and lifecycle reliability — PENDING
Trace fresh consent, cancellation, system lifecycle and result ownership through VirtualDisplay, native producer frames, recovery, repeated start/stop/restart and resource cleanup for both paths. Investigate known CI cancellation and zero-frame failures using bounded, privacy-safe evidence; resolve demonstrated causes, not symptoms. Cover loss of source while audio/output continues and stale callbacks. Acceptance: lifecycle and frame evidence tests remain strict; emulator/device verification is separately recorded.

### 3. Device qualification, low-end efficiency and Smart Auto preflight — PENDING
Combine actual OS memory/thermal evidence, codec capabilities, configuration topology, current capture/preview/audio and safe resource admission; distinguish advertised support, initialization and sustained representative combined workload. Treat unavailable sensors/network capacity as unknown; do not fabricate CPU/GPU clocks or temperature. Implement bounded qualification/invalidation and understandable selected-vs-requested outcomes without silently rewriting custom profiles. Profile and eliminate evidenced avoidable rendering/copying, allocation, polling or logging work before quality reductions. Acceptance: low-, mid- and high-class evidence paths, conservative uncertainty and admission tested, without claiming physical sustainability.

### 4. Runtime adaptation and verification — PENDING
Connect ASI to actual shared and independent encoder groups and preview/render pacing; coordinate thermal, memory, capture, audio, bitrate, FPS and any safe resolution reconfiguration using hysteresis, cooldowns and priorities. Identify bottlenecks from fresh evidence, isolate a congested destination where topology permits, and preserve shared AAC/timing. Verify commands using available post-action measurements; explicitly label codec target readback and receiver outcomes unavailable when not measurable. Handle setter failures, stalled progress, no-effect and recovery without oscillation or competing controllers. Acceptance: integrated synthetic sequences cover action, failed/no-effect and recovery with session retirement; actual Android and receiver behavior remains a distinct gate.

### 5. Real product UI and requested clay transformation — PENDING
Update existing production screens and startup flow for understandable Smart Auto selection, preflight constraints, real capture/video/audio/destination health, adaptation/recovery and actionable failures. Implement consistent dark matte-black convex curved clay panels, dimensional perimeter depth (at least 11dp intended visual depth), raised/recessed controls, compact hierarchy and accessible interactions, without removing functionality or creating a mock dashboard. Review every affected live path and theme. Capture actual running-app screens and compare supplied references when available; fixtures alone do not satisfy visual acceptance.

### 6. Cross-subsystem review and local qualification — PENDING
Review phase diffs, active callers, privacy/security, concurrency, leaks, monotonic timing, A/V continuity, repeated sessions and single/multiple destinations. Add failure, recovery and low-resource tests; run all available focused JVM/Python/static checks and document gaps. Fix detected issues rather than lowering gates. Resolve the latest CI worker exit and dependency-resolution failures with evidence where possible; preserve mandatory checks. Ensure each phase's commit and remote state are recorded.

### 7. Consolidated verification and final acceptance — PENDING
Only after implementation phases are complete and pushed, dispatch one exact-candidate Android CI run; inspect compile, unit tests, lint, packaging, signing, instrumentation and artifact results, and correct failures with necessary follow-up verification. Verify APK version, provenance and SHA-256 if produced. Inspect actual app screenshots when retrievable. Document explicit physical low-end, mid-range and S25 Ultra/BGMI, single/multi-destination, sustained, recovery, gameplay frame pacing, thermal/energy and receiver audio/video acceptance. Final verdict must remain incomplete for any unmet criterion.

## Initial evidence and defects assigned

- Current baseline clean and identical to remote. Current code uses `AsiCoordinator` for some preview/FPS/bitrate decisions, but Android resources and recovery remain distributed (phases 1, 2, 4).
- `StreamingProfileSelector` uses codec advertisement and OS low-memory/thermal preflight, not sustained workload qualification (phase 3).
- Shared ABR is queue-pressure gated; independent network adaptation and readback/effect verification are incomplete (phases 1, 4).
- Prior projection CI reported consent cancellation and valid VirtualDisplay with zero native producer frames; root causes are unproven (phase 2).
- Existing clay material contains geometry/depth machinery but reference fidelity has not been verified using running-app pixels (phase 5).
- CI `47549309792` compiled and passed unit tests but failed lint on the debug receiver; `963108e` corrected registration. CI `47550351665` passed signing configuration but failed when Gradle test executor exited 10, before lint/APK/emulator. Full log retrieval returned EOF. Prior Roborazzi plugin resolution failure did not recur; exact cause unknown (phase 6/7).
- No local Android SDK or physical devices/receiver (phases 2–7 verification boundary).

## Phase evidence and checkpoints

- Starting SHA: `963108eaaae689831d4b30db97a6af69f6ad0301`.
- No implementation phase completed at plan creation. No CI dispatched in this assignment.
- Phase 1 checkpoint: coordinator now requires a fresh successful OS memory observation for preview/FPS/mailbox recovery and manual/automatic bitrate increases, and exposes memory freshness in the ASI measurement snapshot. The bitrate actuator samples monotonic time after acquiring the arbitration lock so waiting for that lock cannot make an expired command look fresh. Decreases still remain eligible. Checked service memory sampling and all bitrate callers; Android execution remains unverified. Focused local JVM suite 81/81, thermal/performance 120/120, safety/product/thermal wiring scripts 6/6, 3/3, 6/6, and `git diff --check` passed. Phase 1 remains **in progress**: other actuators, output-effect verification and lock/contention behavior are not complete.
- Workflow review: `android-build.yml` push filters do not include this branch; performance/phase48 push filters target a different branch and other inspected workflows are manual. No workflow was changed to avoid checks. Required branch-protection configuration remains inaccessible from earlier 403; no claim about unseen required checks.
- Phase 1 checkpoint commit `00b3fac558afa467c01097d187eb475922eb5773` was pushed and remote SHA verified. Further lifecycle review found that a retired coordinator still returned accepted workload evaluations to old native/shared renderer threads. Both production callers check `accepted`; retirement now rejects subsequent evaluations without updating policy or publishing decisions. A session-replacement regression and existing command execution tests passed 6/6 locally; ASI safety wiring 6/6, product wiring 3/3, and diff whitespace check passed. This does **not** serialize retirement against a plan already returned and awaiting actuator application: that race and the remaining authority work still need resolution. No phase is marked complete and Android/device verification has not occurred.
