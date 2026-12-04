# Executed verification and missing benchmarks

| Check | Result | What it establishes |
|---|---|---|
| Pre-change `python -B tools/jvm-harness/run-pipeline.py` |211 pass,0fail | Pure policy baseline only |
| After same harness |214 pass,0fail | Added geometry/pacing tests + existing pure resource/clock/audio/health/epoch contracts |
| `python -B scripts/test_performance_thermal.py` |24 pass,0fail | Actual pure scheduler/geometry/thermal/admission code; overlaps tests above |
| Ten Python source-guard scripts |all pass | Wiring/string/structure checks only |
| Duplicate imports |676Kotlin files,0duplicates | Import hygiene, NOT app compilation |
| Android compile/assemble |NOT EXECUTED: gradle executable missing | NoAPK produced |
| Instrumentation |NOT RUN | NoSDK/ADB/device |
| Physical baseline/after |NOT AVAILABLE | NoFPS/thermal/battery acceptance |

Logs live in`evidence/`. One existing source guard initially failed because it expected an inlinedsceneNeedsContinuousFrames expression now evaluated once per loop; updated assertion preserves animation-demand requirement. Original failed log retained. New hardware instrumentation does real codec configure/start/retirement (unsupported profiles skip); it is neither executed nor a frame-delivery soak.

## Quantitative claims allowed
The deterministic static-clock test advances a simulated60s and asserts600useful100ms waits instead of the old<=8ms polling design. This is an algorithmic wake-count assertion, not a measured mobile CPU/FPS/heat improvement. Normal60FPS/jitter/90–144Hz and stale-deadline tests remain. Quad scratch preserves exact geometry. No real average/median/P95frame interval, drops, native heap, battery drain, E2Elatency, A/Voffset orGPU utilization was measured.

## Required physical matrix
For each device tier (S25Ultra plus representative mid/low tier), pair baseline and candidate under the same game scene, output profiles, network, initial battery/temperature, brightness, charging and preview state. Runs: game-only; one landscape; one portrait; two identical landscape; two identical portrait; mixed orientations; mixed resolutions/FPS; maximum supported destinations. Cross each with preview visible/hidden, overlays/chat/notifications, mic+game, congestion of ONE destination, charging/battery, cold/warm. Warmup15min; sustained30min and60min. Each row must retain source/APKhash, per-output codec names, temperatures as labelled available, thermal/headroom, cumulativeCPU deltas/walltime, PSS/native memory/GC, requested/render/encoder-input/encoded/transport/receiverFPS provenance, capture silence, queue depths, reconnects, sync and limitations.

Existing phone recorder is bounded10min/120samples by design; do not silently extend it or pretend one recording covers60min. Use matched explicit windows plus external/on-device approved profiling and receiver evidence. GPU utilization may remain unavailable through public APIs; do not substitute0.

`DEVICE-TEST-MATRIX.csv` contains paired baseline/candidate30/60minute rows for all listed scenarios after15minute warmup. Every row is explicitly NOT_RUN and numeric fields are blank; this is a test protocol, not fabricated evidence.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
