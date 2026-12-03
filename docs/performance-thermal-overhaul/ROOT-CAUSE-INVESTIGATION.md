# Source-proven waste and remaining root causes

| ID | Evidence / execution path | Implemented correction | Proof boundary |
|---|---|---|---|
| PT01 | OutputFrameClock.nextWakeDelayMs capped sleeps at8ms; DualOutputEngine selected that path merely because referenceContext existed | Compute deadline from pending-content/animation vs100ms static repeat, interruptible by capture/resize/stop; reuse per-loop demand set | Deterministic scheduling tests, not device CPU |
| PT02 | ReferenceSceneSource.Session.tick always called `clock.take(now,true)`; repeated full scene composition without changed capture/animation | Capture callback coalesces immediate wake; tick uses actual freshness or active visual demand; static repeat preserved | Source guards and pure clock tests; GL integration uncompiled |
| PT03 | DirectSceneGlRenderer.quad allocated two arrays per quad, plus draw.finally flattened/copied retention sets each frame | Per-EGL-owner geometry scratch, directFloatBuffer UV puts, reusable identity retention sets | Geometry equality tests; no native allocation measurement |
| PT04 | RtmpClient.handleServerPackets tunnel branch only checked booleans in a tight loop |250ms cancellable suspension, no addedHTTP requests | Source guard; directJAVA path unchanged; not necessarily reachable in normal app scheme gates |
| PT05 | Independent encoder creation chose candidates separately; per-instance advertised hints were not jointly reserved | Joint compatible allocation, canonical alias accounting, exact selected name handed toOutputPipeline | Pure admission tests; platform allocation instrumentation pending |
| PT06 | Thermal status observational only; optional monitor composed at every output draw | Listener/headroom + hysteresis limits optional monitor to30/15fps under persistent severe/critical pressure, slow cool recovery | Pure policy tests only; output quality unchanged |

No measured thermal attribution or installed-incident root cause is established. These corrections remove demonstrable work without claiming they explain every symptom.

## Important unresolved engineering risks
- Independent codec eglSwapBuffers can still block the single render owner in a bad codec/driver; a bounded network queue is NOT proof of EGL isolation. Do not claim one saturated encoder cannot stall a sibling. A fence/worker redesign needs actual driver timing and lifetime tests before replacing ownership.
- Shared downstream RootEncoder force-render remains configured at requestedFPS. The upstream Scene source now avoids redundant full composition, but total downstream idle rendering is not eliminated.
- Static IMAGE is conservatively considered dynamic because GIF/provider revision notifications are incomplete. Timer/chat/alert updates also retain full-rate demand. This preserves features but leaves avoidable work.
- HTTP tunnel buffering/counters, server control/ping handling and synchronousHTTP shutdown remain incomplete. Adding a suspension fixesCPU spin, not full protocol correctness.
- Existing throughput governor's up-step offered-load threshold may prevent restoration after congestion. It is NOT changed here: no unmeasured network/quality policy rewrite or quota changes.
- Complete lock/GC/audio/network profiling, resource leak detection, end-to-end latency and sustained hot-game behavior require a real build and devices.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
