# Mandatory thermal, performance and sustained multi-stream audit

Date: 2026-11-25 UTC. Stage: **READ-ONLY implementation audit + proposed measurement/remediation architecture**.

## 1. Plain-language conclusion

The S25 Ultra is running a game, display, capture, GPU composition, one or more hardware encoders, audio processing and network transmission at the same time; charging may add further heat. A flagship has finite shared power and thermal capacity. **That explains expected sources of heat, but does not prove which source dominates the reported incident or whether the heat is excessive.** No phone telemetry, ambient conditions, charging state, actual selected profiles or receiver measurements were available in this audit.

The most plausible high-cost *app* stages, ordered as profiling hypotheses rather than measured ranking, are game-contending GPU composition (particularly portrait blur and preview), simultaneous video encoders, capture/memory bandwidth and radios. Audio DSP, allocation churn and UI/API wakeups are secondary profiling candidates; their share is unmeasured. Do not assign invented watts, degrees, percentages or sustained FPS.

Confirmed quality-preserving opportunities: improve dependency-driven frame scheduling; avoid unnecessary wakeups; reuse immutable scene plans/buffers/textures; group truly identical render/encode outputs; bound and isolate preview; stop work with no consumer. Changing blur fidelity, FPS, resolution or scene animation semantics is NOT a quality-preserving optimization and needs explicit visible adaptation policy and approval.

**Public release is blocked on establishing a tested sustained workload envelope and addressing demonstrated avoidable work. Safety/stability is not certified.** No physical danger or disabled OS protection has been demonstrated either.

## 2. Baseline / repository protection

Current branch arena/335c0c6e-mobilegamingstreamer, HEAD e1dc6cb372e28c9e91da9b5d046bc623487db47f. This is a dirty worktree, not an immutable published source. At thermal-audit start, 475 status entries (184 modified, 5 deleted, 286 untracked; audit directory contributes an untracked entry). Version remains 0.5.77/code88. No app/workflow/test code changed, no quality/profile/encoder limits changed, no commits, pushes, builds or publishing performed. Baseline fingerprints cover the application source inspected; existing work is preserved.

## 3. Resource / execution-path map

Paths below are relative to `app/src/main/java/com/jubersaleem/mobilegamingstreamer/` unless qualified.

| Stage | Exact source / method | Confirmed work and existing efficiency | Resource and unresolved risk |
|---|---|---|---|
| Capture/resize | capture/DualOutputEngine.kt setupGlOnRenderThread (~445), createVirtualDisplay (~1260), applyPendingCaptureSize (~1022), renderLoop (~850) | One VirtualDisplay/SurfaceTexture OES source shared by independent pipelines; callback coalesces arrival, one latch per notification batch; no CPU screen readback in this path | Capture compositor/memory/texture acquire costs, initial physical-size vs selected-app-size differences, resize/revoke churn; costs not measured |
| Per-output GPU | capture/DualOutputEngine.kt renderLoop:870–984 and drawPipeline; capture/DirectSceneGlRenderer.kt draw:53/render:95 | Own output viewport/transform and hardware encoder surface; per-output frame clocks prevent catch-up bursts | One synchronous owner binds/draws/swaps each due encoder; a blocked swap may delay sibling. Failure isolation does not prove deadline isolation |
| Scene effects | capture/DirectSceneGlRenderer.kt:63–76,103–115,237–243 | Full-size separable nine-tap blur, transition outgoing/incoming FBOs; GPU-resident source | Full output-size fill/texture bandwidth and transient render-target footprint; transitions can render two scenes plus final blend |
| Images/text/backgrounds | DirectSceneGlRenderer.kt background:143/texture:162/draw finally:83; sceneengine nativeScenePlan | Background bitmap cached by config/media/generation, GL image texture cached by bitmap generation; FloatBuffers reused | Plan/list/set allocations every draw; text/animated image provider changes can trigger uploads. No evidence full screen is copied to CPU each frame |
| Local preview | capture/NativeScenePreview.kt draw:58–96 | Only draws when registry has monitor consumer; same capture/GL context, no second projection; detached surface catches don't fail destinations | Attached monitor recomposes selected scene each loop that presents any destination and swaps on shared owner. Registry operations/EGL restoration still occur with no monitor |
| Encoding | capture/OutputPipeline.kt startEncoder:176–210/drain:472–570; H264SurfaceEncoder.kt selectEncoder:126; EncoderCapabilityProbe.kt:37–48 | Hardware-only AVC surface codec enumeration and name-based create in independent path; frame drain waits 10ms, not a naked busy spin | Two different outputs need two codec sessions; hardware sessions still consume power. Driver blocking/utilization unknown; configure success is not sustained performance |
| Shared encode/fanout | capture/DualOutputPlan.kt sameRendering:84/decide:143–166; MultiRtmpStream.kt; RtmpBroadcastService.kt:2136 | All identical profiles can use shared encoder; shared path requests hardware video, first-compatible audio | Once any differs, each destination gets its own pipeline rather than arbitrary compatible subgroup clustering; current independent cap=2. Do not assume supported 3 independent outputs |
| Audio | capture/ProcessedMixAudioSource.kt create:79/start/mixLoop:162–200; Pcm16FrameReservoir/PcmSampleClock; MicrophoneAudioDsp | Shared mic/game PCM, one native-dual AAC path; bounded queues8/leg, 10ms sample cadence, 30ms startup buffer, late timeline handling | DSP/reservoir/mix arrays copied/allocated; mute paths allocate zero PCM; 100 mixer ticks/sec are valid audio work, not inherently a spin. Speaker mix/AEC policy and drift must remain correct |
| Network | capture/OutputPipeline.kt transport generations; rtmp-transport/.../rtmp/RtmpSender.kt onRun:81; capture/MultiRtmpStream.kt | One transport per endpoint, independent callbacks/reconnect; withheld data during outage not fed indefinitely into dead socket | Each endpoint adds upload/TLS/radio and packet work. BaseSender lives in dependency: exact queue byte bounds/enqueue blocking need resolved-source/binary review. TCP retransmissions not equal app retry counts |
| Reconnect | capture/OutputReconnectPolicy.kt:22–55; DualOutputEngine scheduler/retireTerminalPipelinesOnRenderThread:1322 | Budget5, 2/4/8/16/30s backoff per outage; one pending timer per output; transport generations, retiring surfaces on GL owner; reconnect retains encoder | Flapping that genuinely becomes LIVE resets outage budget intentionally; long-term radio/cpu load under repeated success/failure still needs soak. No confirmed runaway reconnect or duplicate codec per reconnect |
| UI/HUD/API | overlay/FloatingControlService.kt tickers:119,1076; capture/RtmpBroadcastService.kt sessionHeartbeat:390; direct/YouTubeLiveStartup.kt nextPollDelayMs:26 | HUD tickers at1s, session heartbeat2s; YouTube lifecycle reads7.5/15s, separate budget; no automatic hidden scraping path found | Visible animations and UI rendering add GPU work; inspect hidden consumer teardown/telemetry quota and redundant rebuilds via traces, not presumed main heat cause |
| Diagnostics/vitals | capture/DeviceVitals.kt readMemory:51/readBattery:69/readThermal:92; diagnostics/PipelineRecording.kt:96–125,185–199 | Battery temp field in tenths °C and OS thermal status distinguished. Optional recording samples5s and defaults off; bounded history. APK hash read once on recording start | No headroom API/controller found. Recording max10min cannot alone provide complete60min trajectory. PSS/GC/APK hashing cause observer load; measure recorder-on/off |

## 4. Mandatory issue register

“Confirmed” below describes source behavior, NOT causal confirmation of S25 heating. All device-temperature effects are unquantified.

### T01 — BLOCKER — sustained thermal and gameplay envelope unknown

- **Status/root cause/evidence:** confirmed missing evidence. Owner reports substantial S25 Ultra heat, but no matched game-only vs streaming resource/thermal traces; prior diagnostic/report acceptance explicitly leaves soak/FPS unverified.
- **Location/path:** capture/DeviceVitals.kt readBattery/readThermal; diagnostics/PipelineRecording.kt start/sampleNow; docs/CRITICAL-CAPTURE-077-DELIVERY.md. Affects every tier, single and multiple streams; multi expected to increase demand.
- **Reproduce:** identical game route/settings/environment, baseline vs1 vs2 outputs, battery and charging, cold and60min; record selected/actual profiles.
- **Impact:** heat/battery/gameplay/streaming stability unknown in magnitude; absence of evidence prevents safe advertised support, not proof device damage.
- **Solution:** supported-API telemetry + controlled matched A/B and receiver frame/audio measurements; publish per-device workload envelopes, not flagship marketing assumptions.
- **Automated tests:** units/source-label units/missing values; bounded long-session sampling/export; no secrets or post-stop worker leaks.
- **Physical:** complete matrix in section7, including game frame-time. **Public release blocked: YES.**

### T02 — HIGH — thermal observations not used for control/admission

- **Status/root cause/evidence:** confirmed design gap. Source searches find currentThermalStatus in DeviceVitals/PipelineRecording but no getThermalHeadroom, thermal listener or thermal decision path. SustainableAbrPolicy is network-throughput adaptation, not thermal control.
- **Location:** DeviceVitals.readThermal:92; PipelineRecording.sampleNow:185; RtmpBroadcastService sessionHeartbeat/ABR; EncoderEvidenceReader.read. All tiers/single+multi; lower thermal capacity potentially more affected.
- **Reproduce:** replay/observe rising OS thermal state during session; requested renderer/encoder workload remains thermally unmanaged by app. OS may throttle regardless.
- **Impact:** risk of sustained excessive demand, declining gameplay/encoder pacing, battery load and disconnects; contribution not measured. Android thermal protections remain intact.
- **Architecture:** single session-scoped ThermalObserver + pure stable policy + actuator arbitration and status reporting (section6); no global quality downgrade.
- **Automated:** all transitions, missing/NaN/stale data, hysteresis/dwell, explicit user mode, no silent adaptation or resource duplication, shutdown and multi-session stale callback tests.
- **Physical:** pressure/cooling transitions and real supported workload; no thermal spoof passed off as device proof. **Public release blocked: YES for claimed adaptive/sustained feature readiness.**

### T03 — HIGH — broad continuous rendering and short idle wakeups

- **Status/root cause/evidence:** confirmed conditional workload. DualOutputEngine.renderLoop:870–874 waits at most8ms when referenceContext != null, regardless of whether scene actually animates. sceneNeedsContinuousFrames:996–1015 returns true for every visible IMAGE, TIMER, CHAT, ALERT (alongside true dynamic sources). OutputFrameClock.take then treats every due frame as changed. Unchanged JPEG/timer/chat can therefore be redrawn at requested output FPS. Not evidence of unbounded FPS or spin: requested cadence still gates drawing and waits block.
- **Tiers/scenario:** all, single independent path and dual; can reproduce stopped game/static scene with an unchanged image/chat overlay at60FPS vs screen-only. Capture itself may still produce display ticks, so actual saved work requires measurement.
- **Impact:** unnecessary CPU wakeups/planning/GPU/codec input opportunities; extra battery/heat and game contention plausible, magnitude unknown.
- **Solution:** per-source revision/deadline scheduler (true video/camera/transition at cadence; static media on content change; timer at displayed granularity; chat/alert only changes/animation). Keep source freshness, required repeats, keyframes, animations and scene transitions. Coalesce capture arrivals and wait for earliest real deadline, not fixed8ms on all scenes.
- **Automated:** static frame count/wakeup budget with fake clock, animation completeness,90/120/144Hz source pacing, mixed30/60 deadlines, stop/revoke wakeups, no new-frame starvation or stale repeats.
- **Physical:** source/compose/input/encoded/transport counters and app CPU/game pacing comparison with unchanged output visual/latency. **Public release blocked: YES until demonstrated avoidable-work risk quantified/addressed.**

### T04 — HIGH — output-sized effects and preview compete on one GL owner

- **Status/root cause/evidence:** confirmed cost structure, suspected bottleneck. DirectSceneGlRenderer.render:103–115 runs two output-sized blur passes; draw:63–76 adds two scene targets during transition. NativeScenePreview.draw:58–96 runs its own scene renderer; DualOutputEngine.renderLoop:943–984 serializes encoder swaps then preview. Caches reuse targets, but do not eliminate each full-frame pass. No measured encoder-swap stall yet.
- **Tiers/scenario:** all, heavier for high pixel-rate dual; compare same scene solid vs blur, preview attached/detached, transition idle/active at same output settings. Single also affected.
- **Impact:** additional GPU sampling/fill/memory bandwidth; preview swap could delay both outputs despite independent sockets. Temperature/game jank/stream pacing effects unknown.
- **Solution:** profile GPU pass timing; preserve fidelity through same-plan/same-source revision caching and reuse identical effect results where mathematical dimensions/transform/time match. Make preview pacing/visibility explicit and bounded; investigate nonblocking preview/consumer ownership only with proper fence/surface lifecycle tests. Do not reduce output or blur quality silently.
- **Automated:** unchanged visual pixels, odd aspect/rotation/blur/crop, transition frame coverage, monitor detach/recreate, blocked preview not blocking destination, retirement resources bounded.
- **Physical:** GPU/frame timeline and receiver P95/P99 deltas, thermals over60min. **Public release blocked: YES for sustained high-load claims; not proven universal failure.**

### T05 — MEDIUM — render and audio allocation churn candidates

- **Status/root cause/evidence:** confirmed allocations; suspected meaningful GC cost. DirectSceneGlRenderer.draw finally:83–90 makes used.toSet/flatten/toSet per output/frame; nativeScenePlan builds plans. ProcessedMixAudioSource callbacks:69–73/mixLoop:187–194 produce copyOfRange, reservoir take and mixed/processed arrays every audio block. Small bounded live queues are not an unbounded leak.
- **Tiers/scenario:** single+multi; animation/media-rich scenes and mic+playback; weaker CPUs/memory may suffer more. Reproduce fixed scene/audio with allocation profiling recorder off/on.
- **Impact:** CPU/GC/memory bandwidth and possible audio jitter; no leak or pause duration measured.
- **Solution:** immutable plan caches keyed by relevant geometry/revisions, reusable scratch sets/arrays and owned buffer pools with explicit downstream lease/copy semantics. Do not reuse codec-owned buffers or corrupt PCM sample-clock/reservoir tails. Cache GPU resources by actual lifetime not every frame.
- **Automated:** bounded allocations after warm-up, stereo/sample-tail correctness, simultaneous stop/mute, async ownership corruption tests, output parity and no stale scene state.
- **Physical:** allocation rate, GC durations, PSS/native/graphics growth, receiver audio continuity/drift. **Public release blocked: conditional if measured to cause instability; profiling mandatory before declaring efficient.**

### T06 — MEDIUM — capability hints do not establish sustained aggregate budget

- **Status/root cause/evidence:** confirmed limit. EncoderCapabilityProbe.comboAnswer/EncoderEvidenceReader.maxInstances validate static size/rate and an upper-bound instance hint, not total game+GPU+codec/radio thermal capacity. DualOutputPlan:143–166 shares encoder only when all match; current independent max2. Root shared path forces hardware video (RtmpBroadcastService:2136), independent OutputPipeline:198–203 uses named hardware AVC. Unexpected software-video fallback NOT found in reviewed source; dependency and actual codec identity still need artifact/device evidence.
- **Tiers/scenario:** single/multi; compare same-profile fanout against different orientation/size/scene outputs. A device offering1440p60 for one codec is not thereby certified for two plus the game.
- **Impact:** codec refusal/throttling, power and per-output latency risk; no measured excessive encoding duplication in existing identical-output path.
- **Solution:** group strictly compatible scene/render/encode profiles if future maximum expands; one acquisition and shared common effects only where valid. Session admission budgets pixels/sec + true aggregate codec evidence and sustained measurements, with UNKNOWN not SUPPORTED. No identical scene assumed merely from equal dimensions. Update advertised supported configurations from measured tiers.
- **Automated:** strict grouping with scene id/crop/codec/bitrate/audio differences, hardware-only selection failure, no second projection, concurrent allocation failure and safe resource rollback.
- **Physical:** inspect actual codec names/format/session count and thermal envelope by tier. **Public release blocked: YES for unsupported maximum-performance claims; not a reason to remove existing destinations.**

### T07 — MEDIUM — long-run cleanup/backpressure/observability not yet proved

- **Status/root cause/evidence:** confirmed evidence gaps, NOT confirmed runaway loop/leak. OutputReconnectPolicy bounded5/outage, one timer; transport generations retained; OutputPipeline.drain:485 waits10ms and withholds dead-transport data; DualOutputEngine retirement:1322 and releaseInternal:1390–1519 release surfaces/codecs/GL/workers. RtmpSender.onRun delegates consumeFrame/enqueue behavior to external BaseSender. Need exact dependency queue behavior and sustained resource snapshots. Visible HUD1s, heartbeat2s and diagnostic5s schedules exist; hidden/stop leaks unproved.
- **Tiers/scenario:** single+multi, flapping network, one slow endpoint, preview/game restore and repeated starts; all tiers.
- **Impact:** possible blocked publisher cross-interference, retained buffers/timers or expensive late cleanup; not an established progressive leak or uncontrolled heating cause.
- **Solution:** verify byte+time bounded queues and nonblocking per-destination enqueue, existing overflow/freshness policy visibly counted (no hidden drops); add lifetime/ownership accounting and cumulative bounded-window long-soak stats. Keep diagnostics opt-in and passive controller sampling cheap.
- **Automated:** slow destination never blocks healthy sibling, repeated successful reconnect vs exhausted outage, failure/release race, zero owner resources post-stop, no periodic wakeups when stopped, no unbounded event backlog.
- **Physical:**60min network impairment,100 lifecycle cycles where practical, before/after PSS/threads/FDs/codec/surfaces, stop-idle power baseline. **Public release blocked: if isolation/leak tests fail; unresolved gate remains.**

## 5. Resource arithmetic — estimates, NOT measured power

At 2560×1440×60, one output presents **221.184 million output pixels/sec**. Two such differently oriented outputs: **442.368 million** before extra blur/transition/preview passes. Two full-coverage nine-tap blur passes add up to ~18 source texture samples/output pixel; actual covered area, cache, bandwidth and GPU implementation affect cost. This is a workload upper-shape estimate, NOT GPU utilization, temperature or watts.

One RGBA8 2560×1440 color target is **14,745,600 bytes (~14.06 MiB)** before alignment/driver overhead. A blur target plus two transition color targets is ~42.19MiB/output if retained, excluding encoder queues/depth/driver memory. Real allocation depends effect use and target reuse. Target caches persist until releaseOutput/release, so compare high-water retention after transitions to a leak rather than assume they are identical.

Raw stereo PCM16 at48kHz =192,000 bytes/sec per leg; microphone+playback ~384,000 bytes/sec before repeated processing/copying and AAC. Data rate alone does not quantify DSP CPU. Upload budget is sum of per-destination encoded video+audio + protocol/TLS/retransmission overhead. RTMP fanout saves encoding, not duplicated uploads/radio energy. Lower bitrate often saves radio load; it does not remove most composition/encoder pixel work.

## 6. Proposed adaptive architecture — NOT implemented or approved

### Session ownership and capability

- One ResourceCoordinator per user-started session with explicit output owners. At most one capture producer/reader; one immutable source/plan snapshot shared safely where possible. GPU common-pass caching keyed by frame/revision/transform/dimensions/color/effect parameters. Different scenes/orientations remain independent. No forced one-encoder output collapse.
- Encoder admission: actual hardware codec identity, exact size/rate, concurrency hints + prepare result + measured sustained envelope. RAM/low-memory warnings included. No live synthetic codec stress probes stealing resources from game.
- Keep configured/requested, active/applied and measured settings separate. UI always labels reductions, reason, affected output and time. Existing network ABR and new thermal policy must arbitrate once, not oscillate or fight.

### Thermal observer

- Android currentThermalStatus / OnThermalStatusChangedListener(API29+), removed on stop. On30+, headroom at a supported conservative cadence (not per frame; respect platform throttling guidance and return NaN/unsupported). On newer Android use threshold/headroom callbacks only with availability guards. Headroom is a dimensionless relative forecast, not temperature or universal seconds-until-failure. Unsupported/stale = UNKNOWN, not safe/zero.
- Read battery deci°C using battery broadcast and label battery °C. Do not use battery °C as SoC temperature or interchangeable thermal policy. Track charging/source state and battery saver. Temperature rise during charging is a separate comparison, not reliable app power estimate.
- Hardware/oem shutdown/throttling always authoritative; never override clocks, disable thermal policy or force performance mode. No invented Samsung sensor access.

### States / operating rules

| Policy state | Android status cue | Proposed actions |
|---|---|---|
| UNKNOWN | No supported/fresh signal | Show unavailable; no fake normal. Use measured pacing/queue/memory failure protection, conservative admission from known evidence |
| NORMAL | NONE, stable available headroom | Requested workload within validated envelope; no unnecessary test workloads |
| ELEVATED | LIGHT/MODERATE or validated headroom trend | Inform user; eliminate redundant wakeups/composition/cache rebuilds; pause nonessential hidden UI animations/preview only per disclosed preference; preserve on-air content semantics |
| SERIOUS | SEVERE or corroborated sustained pressure | Apply pre-authorized per-output adaptation ladder with explicit active settings: e.g. preview first, then lower output FPS/size only if allowed and endpoint/codec lifecycle safe. Offer user choice; no silent “60FPS” label |
| CRITICAL | CRITICAL/EMERGENCY/SHUTDOWN | Clear warning; transparent controlled workload/output stop using preselected priorities. Shared-source stop truthfully affects all consumers; independent destination retirement must not kill healthy sibling. Respect OS termination; no reauth loops |
| RECOVERING | Lower pressure sustained | Measured dwell/hysteresis, one controlled step at a time; do not immediately restart stopped streams or restore full quality on first cool sample |

These are policy proposals, not arbitrary certified thresholds. Dwell times/headroom limits and adaptation order require baseline calibration. Critical OS events should not wait for an arbitrary dwell designed for ordinary quality adaptation. Quality mode can offer user-approved adaptive vs fixed-with-warning/controlled-stop behavior; approval needed. Resolution/encoder changes may need codec/transport renegotiation; never pretend they are seamless. Reconnect must not create duplicate encoder sessions or stale audio epochs. Encoder complexity tuning is vendor-dependent and may affect quality; inspect support and benchmark before use.

## 7. Repeatable S25 Ultra physical test protocol

### Controlled conditions

Record model/SoC as reported, Android/OneUI/build, app source/APK hash/version, game/version/map or repeatable route, game graphics/FPS cap, display refresh/resolution/brightness, case/cooling/accessories, ambient °C, starting battery% and battery°C, network type/band/signal, destination geography, encoder names, mic/headset/speaker mode and permissions. No actual device readings available now.

Compare matched game-only vs app local-preview-only vs streaming. Use repeatable game workload (not menu for baseline versus battle for stream); randomize trial order and cool to comparable observed starting conditions. No freezer/unsafe cooling or deliberate heating beyond OEM safety. Log OS warnings and stop per OEM guidance.

Proposed design: cold-start first10min and sustained at least60min, with checkpoints0/5/10/15/30/45/60 and cooldown. Initial repeated trials at least3 matched runs/configuration to estimate variability; expand as needed. These are **test durations/sample design**, not thermal acceptance thresholds or executed tests. Safety overrides duration. Repeat charging vs battery separately at comparable state of charge; document charger/wireless/wired and power. Charging battery level cannot estimate app power.

### Matrix — every physical row currently NOT VERIFIED

| Run | Workload |
|---|---|
| A | Gameplay only, app not broadcasting; identical landscape and portrait baselines |
| B | App open/local preview only vs preview hidden, no broadcast |
| C | Landscape single destination:720/1080/1440p ×30/60 where hardware actually permits |
| D | Portrait single, same combinations; solid vs blur scene controlled comparison |
| E | Two identical outputs shared encoding, same settings as matched single |
| F | Landscape + portrait independent outputs; supported profile pairs, mixed30/60 and equal rates |
| G | Actual maximum admitted configuration; discover routing limits first (current independent cap2); never increase constants for test |
| H | Same game/scenes with preview attached/detached and static overlay vs animated overlay/transition |
| I | Authoritative YouTube LIVE → minimize2min → restore; repeated cycles, rotations and surface/Activity recreation |
| J | One slow/disconnected endpoint; intermittent loss/flapping; all-network loss/recovery |
| K | C–J on battery vs documented wired charging; wireless charging separately if supported/used |
| L | Mic only/game only/mixed; speaker/wired/Bluetooth; teammates excluded/permitted by game policy |
| M | Stop → idle → restart, after long soak; compare resources/power to pre-session idle |

Start with owner's failing real configuration when supplied; exhaustive profile cross-product is large, prioritize boundaries and expand until supported envelope justified. Rejected unsupported configurations must show honest refusal, not attempt unsafe benchmarking. No simultaneous stress tools manipulating system thermal controls.

### Measurement sources and limitations

| Metric | Supported/legitimate source and unit | Missing-data discipline |
|---|---|---|
| Battery temperature | ACTION_BATTERY_CHANGED EXTRA_TEMPERATURE, tenths°C → °C | Battery ONLY, not SoC/GPU/skin; unavailable not0 |
| Thermal status/headroom | PowerManager OS enum + relative forecast/API availability | Enum not utilization or proof of throttle frequency; headroom not°C. Device support varies |
| CPU process | Process.getElapsedCpuTime or /proc/self/stat deltas + monotonic clock; core-equivalent% | Can exceed100%; not game/system CPU. Frequency counters require permitted Perfetto/system/OEM tooling |
| GPU load/frequency/encoder utilization | Android GPU Inspector/Perfetto supported counters or manufacturer-supported Samsung tooling if actually available for device/build | Often restricted/unavailable; do not infer from encodeFPS or battery°C. Do not require owner root/ADB |
| Game FPS/frame-time/input | Authorized game/OEM frame-time tools, FrameTimeline trace where available; high-speed input test if available | Our app's FrameMetrics does not measure BGMI. App render FPS ≠ game FPS; manual feel not quantitative latency |
| Capture/composition/codec | Existing VideoPipelineProbe stage counts + monotonic PTS/per-output queue/latency statistics | Count unique latched source PTS vs presented/repeated frames; input swap ≠ encoded output |
| Network | Successful socket bytes/packets vs enqueue/codec counters; queue bytes/age; receiver PTS/frame counts | TCP write success ≠ viewer receipt. Retransmissions only supported socket/system/network capture evidence |
| Memory/GC | PSS KB, Java/native/graphics when supported; Debug runtime stats/cumulative GC deltas; profiler allocation sample | Separate high-water reusable cache from persistent slope/leak; profilers alter timing |
| Audio | PCM sample counts, underruns/gap/mixer-lateness, AAC PTS; receiver audiovisual marker | Drift requires receiver clock/markers, not local mic-running flag |
| Battery drain/power | BatteryManager charge counter µAh/current µA/energy if supported; baseline deltas and elapsed hours | Report unsupported sensors and current sign convention; percent/hour coarse; no watts from temperature or charging% |

Existing opt-in diagnostic window is5s/10min; cannot claim it records all60min. Proposed passive long-session summary uses bounded windows plus event timeline and privacy-preserving phone export, not unbounded raw frame/trace storage. No per-frame logcat spam. Diagnostic overhead control run mandatory. Optional developer/OEM trace tools supplement, not mandatory PC/ADB workflow for owner. Precise external game metrics may remain unavailable without supported tooling; label BLOCKED.

## 8. Device tiers / admission, not promised presets

All current app minimum OS/API29, GPU surface AVC capability and memory/runtime permissions apply; no minimum RAM or codec concurrency established by testing. Price/brand/RAM alone cannot predict thermal sustain.

| Tier | Evidence needed | Initial experiments ONLY, not advertised support |
|---|---|---|
| Entry | Hardware AVC at lowest supported profile, memory budget under real game, OS/API support | Start single720p30, no guarantee even this passes |
| Lower mid-range | Single1080p30 vs720p60 sustained; queue/thermal margins | Trial compatible-output fanout before second codec |
| Upper mid-range | Dual720/1080 and supported mixed orientation/rates, game frame budget | Determine per-device independent-output ceiling |
| Flagship/S25 Ultra | Same tests,1440p/60 boundaries and charging soak | Max advertised hardware rate is NOT supported sustained dual guarantee |

Do not globally lower quality based on tier. Select proposed defaults only after measurement and clear user confirmation; actual admitted profiles and measured limits visible. Emulator tests validate policy/lifecycle logic, not these thermal envelopes. No representative entry/mid-range physical device is currently available in this session.

## 9. Acceptance criteria and result sheet

All physical criteria **BASELINE REQUIRED / NOT VERIFIED**. Set justified numerical limits only after matched trials and owner UX goals; never fabricate a passing threshold.

- Supported workload remains stable through60min, charging separately; no recurring encoder/capture stalls, disconnects, source regression or progressive thermal rise attributable to avoidable work. Natural warm-up is not itself failure; document plateau, thermal trend and causal A/B evidence.
- Game P50/P95/P99 frame times, long-frame distribution/input latency vs game-only baseline; app incremental degradation budget to be agreed from measurements. Average FPS alone insufficient.
- Distinct capture/compose/encoder-input/encoded/socket/receiver rates; unique/repeat/dropped/late frames and per-output jitter/latency.60FPS label only requested unless measured windows support actual delivered cadence; publish duration/window/distribution.
- Memory/FD/thread/GL/codec owner counts bounded after warm-up, repeat cycles and post-stop; no unexplained persistent growth. Allocations/GC pause budget baseline-derived.
- Actual named hardware codec for each output; no unexpected software video path. Per-output queues bounded in bytes/time with honest loss/backpressure metrics; one impaired destination does not stall healthy sibling.
- Stable audio PCM/AAC timing, no audible recurring underruns, receiver A/V offset/drift budget measured and agreed, no changes to source-app capture restrictions.
- Thermal pressure causes correct observable actions, hysteresis and recovery without oscillation. Unsupported sensors degrade honestly; failed/released session callbacks cannot reconfigure new stream. Critical stop is explicit, no hidden restart.
- CPU/GPU/wakeups and battery drain compare to baseline; no capture/encoder/audio/report workers remain doing streaming work after stop. Battery acceptability threshold by measured supported configuration, not arbitrary “cool” promise.

Per-run template: run-id; device/OS/game/build/APK; ambient/start state; charging/network; scene/profile/output/codec; requested vs active; test duration; battery°C and OS status/headroom trajectory; resource/GC/queues; game/frame/audio/network percentile metrics; thermal events/adaptations; receiver result; stop-idle result; PASS/FAIL/BLOCKED and reason; artifact location/redaction. No run populated here because no device trial occurred.

## 10. Verification performed / next authorization gate

This addition inspected source paths and existing safeguards only. No new emulator, physical thermal, gameplay benchmark or release build run. Existing117 Python checks and669-file import audit from initial audit remain source-only evidence; they do not test thermals. Production source fingerprints rechecked after documentation changes.

Before implementation: owner approves scoped architecture and adaptation choices; acquire matched S25 failing-config traces and supported-device baselines. Then independently test scheduling/cache/preview changes for visual and lifecycle parity, add pure policy tests, re-run all exact-source Android gates and physical/receiver soak. No code modifications, feature removal, global quality reduction or hidden thermal handling in this stage.

Official API reference used:
- https://developer.android.com/games/optimize/adpf/thermal — supported thermal monitoring/adaptation guidance and device limitations.
- https://developer.android.com/reference/android/os/PowerManager#getThermalHeadroom(int) — headroom/status/listener capability and availability. Full method contract/call-rate limits must be checked during implementation, not inferred from a summary.

**Final thermal verdict:** efficient mechanisms exist, but device-aware sustained support is not demonstrated. Significant avoidable-work candidates and a confirmed thermal-control gap warrant priority remediation. The exact measured reason for this S25 Ultra incident and most-heating component remain UNKNOWN. No public-release thermal/stability approval is given.
