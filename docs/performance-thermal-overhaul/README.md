# Performance / thermal engineering — implementation candidate, NOT accepted

The repository-wide audit is **PAUSED**. Its reports, evidence and ledgers were not edited by this work. This work implements performance changes; it does not certify the whole product.

## Implemented and locally tested
- Deadline-aware independent renderer sleeps; static scenes no longer trigger an8ms wake cap.
- Shared Scene source coalesces capture events, retains early frames, distinguishes static scenes from animated content, and renders on useful deadlines.
- Reusable geometry/UV buffers and image-retention sets remove recurring composition allocations without changing pixels/blur/transitions.
- Joint independent hardware-codec allocation checks size/rate/bitrate, explicit codec choice, per-canonical-codec instance hints and critical OS thermal state before EGL startup. Performance points are advisory evidence, not sustained support.
- Service-lifetime thermal listener + existing-heartbeat headroom sampling; persistence/recovery hysteresis budgets the optional local monitor only, with diagnostics/notification disclosure. No encoded output or audio setting is silently reduced.
- Tunnel post-publish loop now suspends cancellably rather than busy-spinning. Its protocol/control shortcomings are not represented as solved.

## Evidence
Baseline focused pure-JVM pipeline tests: **211 pass / 0 fail**. After: **214 / 0**. New focused policy suite: **24 / 0** (overlaps existing pacing/geometry tests; do not sum as unique coverage). Ten source-guard scripts pass. Android instrumentation additions exist but are **not compiled/executed**.

## Blocking acceptance gaps
**No new APK exists.** Android compilation/dependency resolution, instrumentation, physical baseline and15/30/60minute before/after measurements remain open. No sustained2K60, temperature reduction, battery improvement, native-resource leak freedom, or GPU isolation is claimed.

Local Gradle/wrapper/SDK/ADB are absent. Only a local pure-JVM compiler/runtime was provisioned in ignored `.cache/`. CI can build Android, but its current build workflow has a publication side effect on dispatch; it was not run. This dirty candidate is not in any commit. Latest user forbids commit/push, so CI cannot check out it faithfully without a separately authorized source-transfer route. Existing historical APKs must NOT be substituted.

Start with [baseline](BASELINE-AND-REGRESSION-ANALYSIS.md), [root causes](ROOT-CAUSE-INVESTIGATION.md), [tests](TEST-AND-BENCHMARK-RESULTS.md), [build verification](BUILD-AND-APK-VERIFICATION.md), and [remaining work](REMAINING-LIMITATIONS.md). All twelve requested reports are present and distinguish actual changes from unimplemented work.


## Latest execution update

See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md). Candidate now committed/pushed; exact-source Android compile, unit tests, lint and signed debug APK packaging passed in CI. Emulator verification failed; major isolation/grouping/per-output thermal work remains open. No final acceptance or physical improvement claim.


## Delivery checkpoint

See [DELIVERY-STATUS.md](DELIVERY-STATUS.md) for the downloadable exact-source APK, SHA256/signature/source identity, successful emulator installation/launch/selected instrumentation, latest failing app unit test and explicitly open architecture/physical acceptance gaps. Overhaul remains incomplete.
