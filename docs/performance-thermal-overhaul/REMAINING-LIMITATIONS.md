# Remaining limitations — task not complete

## Immediate hard acceptance blockers
1. Android build/dependency resolution and APK creation unavailable locally; exact dirty source cannot be built byCI without a permitted source-transfer route. No commit/push authorized. Existing workflow can publish and was not run.
2. No attached physicalAndroid device, game, server/receiver or installed-incident sourceidentity. NoS25Ultra, lower-tier,15/30/60minute baseline/after data.

## Engineering still required (not quietly labelled done)
- Android compile and platform instrumentation of all changed glue; first-frame/resize/minimize/restore/revocation/repeatedstartstop and real hardwarecodec allocation tests.
- Complete dependency-driven invalidation for stillimages/widgets/transitions/editor changes; staticrepeat floor remains10FPS and shared downstreamGLforce-render remains requestedFPS. ZeroidleGPUwork is NOT delivered.
- Profile actual render/codecGLswapblocking and redesign fanout with proper bounded producer/fence ownership if stalls are confirmed. Current serialEGLowner still couples encoder backpressure.
- Group equalencoderprofiles in a mixed multi-output set; keep isolation and scene/audio/framing semantics. Existing all-identical sharing retained, not generalized.
- Sustained per-output overload/freshness/CPU/GPUbudget estimates, appropriate user-visible explicitprofile transitions/recovery, measureddeviceprofiles andRAM/GPUheadroom admission. Current thermalcontroller only budgets optionalmonitor and refusescriticalstartup.
- Full tunnelHTTPadmission/counters/control/keepalive/cancel/shutdown correctness, not merely loopCPUfix.
- Receiverpublication/FPS, audio-onlyvs-video-stall recovery and independentdestinationcongestion under load. Existingmetrics never become measurementproof just because codecompiled.
- Post-congestion bitrate-restoration issue and complete mediaallocation/uploadprofiling.

The user-requested full overhaul, successful build, verified installableAPK and sustained2K60 acceptance remain **INCOMPLETE**. Existing audit remains paused and intact. No universalperformance/heatclaim is made.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
