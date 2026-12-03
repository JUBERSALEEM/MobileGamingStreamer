# Capture and rendering changes actually made

The existing single-captureOES architecture is retained; reverting toCPU screenshots/bitmaps would violate both workload and feature requirements.

## Independent route
OutputFrameClock retains pending producer notifications until a due presentation. nextWakeDelayMs now accepts animation demand and waits to the relevant deadline rather than polling every8ms. DualOutputEngine computes visible animation demand once per loop using a reusable set. Native frame/resize/teardown notifications still interrupt its monitor wait. Capture latch occurs before presentation selection. Per-output clocks, common sessionPTS, no catch-up bursts and existing100ms static repeat remain. The original first-frame/resize timeout is unchanged; no fake black startup frames added.

## Shared route
ReferenceSceneSource's capture listener schedules a coalesced tick on its existing Handler. No new thread. Early producer notifications remain pending inOutputFrameClock. Tick reads frozen programmeScene/transition, treats actual capture/animation as dirty, and schedules useful deadlines. Resize callbacks wake the owner and clear old hasFrame exactly as before. Static scene edits remain visible on the bounded repeat tick; no general scene invalidation bus yet. Before first frame it checks the original4s startup bound at50ms cadence, never Object.wait(0).

## Ownership unchanged
GL operations remain on their existing owner. VirtualDisplay count, MediaProjection registration, capture epoch/lease sequencing, asynchronous cleanup completion and stop ordering are not bypassed. Existing capture-only empty-input instrumentation fixtures do not require an encoder. Shared RootEncoder force-render downstream still needs measurement/redesign; do not confuse reduced Scene draws with a claim of no idle GPU work.

## Validation still required
Run actual portrait/landscape1440p, resize/rotation, first-frame, minimize/restore, revocation, capture/encoder restart and repeated resource retirement tests. Re-run DirectSceneGpuTest, DestinationSceneGpuTest, IndependentProjectionStartupTest and projection pixel tests. These were not executed here.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
