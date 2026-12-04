# Focused implementation changelog

All changes are uncommitted on the original branch, layered onto preserved user changes. Version/signing/dependencies/manifests/quota/permissions/licensing untouched.

1. `capture/OutputFrameClock.kt`: content/animation-aware useful-deadline wait, bounded1–100ms; pending-frame retention and phase preservation unchanged.
2. `capture/DualOutputEngine.kt`: reuse animation-demand set, one pipeline snapshot per tick, deadline waits, joint hardware admission beforeEGL, exact assigned codec names. Capture-only instrumentation path retained.
3. `scene/ReferenceSceneSource.kt`: coalesced producer/resize-drivenHandler wakeups, truefresh/dynamic rendering demand rather than unconditionaldirty; original startupbound and cleanup remain.
4. `capture/DirectSceneGeometry.kt`, `DirectSceneGlRenderer.kt`: reusable quad scratch/UV puts/identity retention sets and retirement clearing. Geometry and features preserved.
5. `capture/EncoderCapabilityProbe.kt`: isolate per-entry query failures.
6. New `EncoderWorkloadAdmission.kt` / `EncoderWorkloadReader.kt`: boundedjoint allocator, canonical codec instance budget, size/rate/bitrate/named-codec checks, optional performancepoints, no hidden downgrade.
7. New `ThermalWorkloadPolicy.kt` / `ThermalWorkloadMonitor.kt`: thermal event lifecycle/headroom, persistentpressure/coolrecovery, optional monitorbudget, critical startuprefusal. No encoded-output qualitymutation.
8. `NativeScenePreview.kt`: apply only localmonitor budget beforeGLcomposition; resetclock onretirement.
9. `RtmpBroadcastService.kt`, `PipelineDiagnosticsCard.kt`, `diagnostics/PipelineRecording.kt`: thermal lifecycle/sampling on existingheartbeat, visible notification/diagnostics and separate numericmonitorbudget fields.
10. `rtmp-transport/.../RtmpClient.kt`: cancellable250ms tunnel branchpause instead ofspin; no additionalnetworkcalls or directsocket behaviorchange.
11. New purepolicy tests, additional geometry/clocktests, new hardwarestartup instrumentation, focused verification scripts and updated sourcewiring assertion. Audit history untouched.

See evidence/preservation-current.json for exact changedbaselinepaths; evidence/candidate-source-manifest.json identifies sourcecontent without committing. Broad pre-existingGitdiff is NOT entirely this assignment's patch. NoAPKproduced.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
