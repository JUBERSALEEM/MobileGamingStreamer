# Phase 4.8 — execution ledger

Status: software CI PASS with native hardware-capacity exclusions; physical acceptance PENDING. See final delivery section for exact scope; no blanket hardware/completed-overhaul claim.

Starting checkout: current authorized branch `arena/335c0c6e-mobilegamingstreamer`, local HEAD `e1dc6cb372e28c9e91da9b5d046bc623487db47f`, substantial apparent dirty state. Fetched remote HEAD `20e3b7383c25ddc12ca57f11b8cc9b5ecec66a04`, descendant of local HEAD. Every fetched remote tracked blob matched workspace bytes (zero differences). Seeded exact remote index without writing workspace bytes and fast-forwarded; all 1,271 initial file SHA256 identities preserved. Original previous delivery/report unchanged. Evidence under `evidence/`.

Original candidate source `ad6752cd9a39a0948ec65d33c21c7f8598f72c8d`, 0.5.77-debug/code88. Original failing CI run47084479981 has app2744 tests/1failure. Complete original 4,265-character failure stack was recovered losslessly via the authorized runner and retained as `evidence/original-complete-failure-stack.txt`; sandbox artifact redirects are outside allowed hosts. Root-cause evidence is detailed below.

## Implementation checkpoints (not acceptance)

- `e5d063e`: starting reconciliation and original-JUnit extraction via runner.
- `0b6bd53`: bounded fenced EGL handoff, initially35 pure tests pass; explicit WIP.
- `4a50790`: compatible subgroup ownership/admission and native handoff instrumentation,83 pure tests pass; WIP.
- `3ec1574`: original chat test synchronization defect fix and forced scheduler-order regression. Original XML stack preserved under evidence: failing assertion line66 (`reads > 1`), after `SENT` publication. Production performs outbox delivery before next stream read: no happens-before edge; production chat/API behavior unchanged. Await explicit second-read event within original deadline; retain every assertion. Regression gates callback ordering so legal one-read/SENT ordering occurs deterministically.
- `ebec84c`: per-output thermal/local speculative-work budget;92 pure policy tests pass,20x chat-class CI repetitions plus full unfiltered suites configured. Encoded resolution/FPS/bitrate and audio never silently changed. Encoded-profile changes remain advisory, not automatic quality adaptation.

EGL model: capture and scene composition keep one parent context; two immutable RGBA texture slots per actual encoder, one producer-local FBO per slot. Ownership FREE→PRODUCER→QUEUED→CONSUMER→FREE; EGL fence+flush transfers GPU write completion. Worker waits on GPU fence, draws completed2Dtexture to its own shared-context encoder window, completes sampling before releasing slot. Only worker can swap codec window. Full mailbox refuses composition before drawing (explicit backpressure), not unbounded buffering. Frames older250ms or invalidated by resize/retirement are drained without presenting stale video. Cleanup closes producer/FBO ownership, stops codec, joins worker, then destroys shared EGL/capture; a native stuck worker retains required resources/lease rather than destroying live objects. Shared driver/GPU hangs cannot be solved by thread separation and remain physical verification concerns.

Grouping: strict normalized complete DestinationProfile (codec selection, resolution, orientation, rate, effective bitrate, scene, scaling/crop, audio contract) plus I-frame interval. Each group has one codec/drain/EGLpresentationworker/composition; each destination keeps its own RTMP client, generations, bounded backlog/keyframe gate, sent counters and reconnect timers. Runtime admission counts group leaders and honors canonical aliases. Retiring a leader destination closes only its socket while codec survives remaining members. Final member retirement stops group codec. Different groups remain independent. Profile/level currently negotiated uniformly by the same MediaCodec configuration (no exposed separate per-destination level field).

Thermal policy: observes existing service-owned OS status freshness; local mailbox saturation attributed to its own group. Severe10s pressure targets most expensive shared workload first, critical global status bounds speculativework for allgroups; local2s pressure constrains only that group. Slot budgets2→1 do not revoke outstanding leases;60s known-cool recovery/min30s transitions restore pipelining. Unknown/stale global thermal data never asserts global recovery. Per-destination diagnostic decisions show when a shared group budget applies. This reduces avoidable pre-rendered work, not encoded quality; temperature/power improvements remain PENDING physical measurement.

## Additional verification notes

Local authoritative-source policy compilation:92PASS/0FAIL (includes mailbox ownership/saturation/stall/recovery/retirement/cancellation/epochs, grouping compatibility, admission and thermal cases). Pipeline214PASS/0FAIL; these overlap and are not summed. Wiring5PASS, multistream-hardening9PASS, scene-workload5PASS. Generic `tools/jvm-harness/run.sh` cannot compile generated gRPC/protobuf dependencies with its import-only census: BLOCKED locally, log preserved, not a filtered substitute for actual Android Gradle full suites. Authorized CI is the build/full-suite authority.

Source review identified and repaired an attachment/format race: subgroup registration and cached SPS/PPS/actual-format snapshots now share a lock, so late consumers cannot miss the codec format event. No socket/native operations occur under that group lock. Output failures keep separate transport generations; codec/EGL producer failures retire only the affected whole encode group. Reconnecting members request a group keyframe without restarting capture or audio. Probe labels distinguish encoder backpressure/stale input from transport drops; successful presentation records only occur after the worker's actual swap, not producer submission.

Important verification scope: bounded mailbox deterministic tests prove scheduling/ownership behavior under artificial stalls; native shared-context test checks fenced pixel integrity and a blocked presentation callback with healthy sibling progress. It is not a physical driver-induced `eglSwapBuffers` hang test, receiver throughput measurement, or proof of sustained2K60. Mixed-profile hardware throughput, real endpoint partial failures and encoded-quality/temperature acceptance remain physical/external gates. No production YouTube API/quota/poll policy changed.

## First integrated CI result — exact evidence, not overall acceptance

Run47095816247/source`ebec84cf2b842ca3ef9be4bd3225ae610af06d5a`:

- PASS Android compile/package/signature/artifact.
- PASS corrected chat class20 consecutive forced runs (4 tests each), followed by full unfiltered app2769/0fail/0error/0skip, scene-engine231/0/0/0, RTMP67/0/0/0 and lint. Exact module totals independently extracted from archived JSON by read-only evidence run47101191751; evidence preserved.
- FAIL native instrumentation: process crashed in `IsolatedEncoderSurfaceTest`, instrumentation code0/shortMsgProcess crashed. Emulator logged bad color buffer handle; no native stack was preserved by that historical workflow, so exact driver-level cause is NOT established. Original test used a pbuffer as the encoder window; revised test uses actual SurfaceTexture native windows, validates received pixels on the consumer context and retains saturation/stall/retirement/owner assertions. This is not permission to relabel the original crash as passed. New native result required; additional native logcat capture enabled.
- Run47100729703/sourcec49dc13 was explicitly canceled as superseded while compiling: it still contained the already-crashing pbuffer test, whereas the pending74eef42 source exercises native windows and captures crash diagnostics. No pass inferred from canceled run, and no assertions removed.
- Other intermediate pending workflow runs were replaced by GitHub concurrency when newer candidate source arrived; final run must be reported by exact source, not borrowed from older APK.

Complete original failure retrieval uses lossless<=2800character annotation chunks; the earlier `original-failure-stack.txt` was an API4096character excerpt and is historical, NOT a complete stack claim. Complete original XML/failure text remains in the archived artifact and chunked retrieval evidence.

Additional integration fixes: destination-format publication and frame enqueue now use a bounded synchronous isolation helper: a single transport enqueue or failure-observer exception cannot escape into the group codec drain. Three deterministic fault/recovery tests added; focused policy suite95PASS/0FAIL. Destination retirement uses a completion gate to avoid concurrent duplicate release by destination and group retire paths. No encoded buffer escapes its MediaCodec release lease; each destination gets an independent ByteBuffer view for enqueue.

Tradeoffs: two full-size RGBA slots per encode group add `2*width*height*4` bytes of GPU texture storage plus one GPU copy pass and shared-context fence/sampling synchronization. This is an isolation boundary, not evidence of lower power/temperature, and not a buffer-growth workaround. Storage is fixed at construction, never grows under imbalance. A saturated output cannot allocate additional textures or block producer admission. The one-slot thermal budget changes speculative depth, not the configured encoded profile; delivered FPS remains measured, not promised. Pixel rate is a workload ranking estimate, not a temperature measurement.

Run47101452274/source74eef42 completed PASS Android build, full suites/lint and native-window instrumentation `OK (6 tests)`. This aggregate native total did not distinguish assumption skips; final workflow uses raw instrumentation status to report pass/skip/fail separately. Do not infer hardware capacity from the aggregate. Exact annotation evidence preserved.

Final-source run47104815111/source2fbb291 failed BEFORE compilation: unchanged Roborazzi plugin1.79.0 could not be resolved from Google/MavenCentral/GradlePluginPortal. Not a Kotlin compile-error diagnosis. Read-only evidence runs47105550400,47105644631,47105721068 retrieved exact Gradle context despite sandbox artifact-host restriction. No dependency version changed or UI/screenshot support removed. Retry uses Gradle dependency refresh and info diagnostics; that run was BLOCKED. Subsequent dependency-refresh retry succeeded without dependency-version changes (see final delivery).

## Final delivery — exact binary, not the superseded candidates

**Build/test/install/launch CI PASS:** [47108410077](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47108410077), source **10ea1b0c37e301e03f4bdd25602dc4b5c1a80b4e**, source tree `d1df29e4e8ef687f0222218758f6a65ed9f3a252`. Latest runtime implementation is `8421193`; `10ea1b0` adds stricter launch verification. Later commits only retrieve read-only evidence and document/reconcile delivery; they are not the APK source.

[Download debug APK artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47108410077/artifacts/15721885213) (GitHub sign-in may be required; extract `app-debug.apk`; artifact, not a release).

- Application ID `com.jubersaleem.mobilegamingstreamer.debug`, **0.5.77-debug / versionCode 88**, minSdk29, compileSdk36. Manifest/binary metadata independently retrieved in read-only CI47110076050.
- APK SHA256 **4222a8672f51969c539bd0cc77fb0988e530aa140171aa7deb1e4ae81ef2b4a2**.
- APK signature verified, v2, one RSA2048 Android Debug signer; certificate SHA256 **9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b**. Existing tracked debug signing key unchanged; no new secrets committed.
- Runner-reported build start `2026-12-03T12:44:04Z` (recorded verbatim as CI evidence, not inferred from session date); Temurin17.0.21.1+2, Gradle8.13.
- PASS production and instrumentation compile/package, signature/package checks, unfiltered Android unit tests, lint, emulator APK installation, `am start` **Status: ok** and live application PID before instrumentation.

| Verification (separate, not summed) | Tests | Failures/errors | Skips |
|---|---:|---:|---:|
| Original continuous-chat class, 20 forced iterations | 80 | 0 | 0 |
| Full app unfiltered Gradle unit suite | 2773 | 0/0 | 0 |
| Full scene-engine unit suite | 231 | 0/0 | 0 |
| Full RTMP transport unit suite | 67 | 0/0 | 0 |
| Native instrumentation | 3 passed | 0 | 3 |
| Local focused policy/ownership/thermal tests | 96 | 0 | 0 |
| Local pipeline regression harness | 214 | 0 | 0 |
| Local integration wiring | 5 | 0 | 0 |

The native **three assumption skips are exclusions, not passes**. Hardware codec capacity is not established by this emulator. Native bounded-window fenced-pixel/stalled-callback isolation is distinct from actual hardware encoder admission and from a real GPU-driver swap hang. Physical/external throughput, heat, receiver FPS and endurance remain PENDING. The earlier native crash and plugin-resolution failure remain in the preceding ledger; they are not hidden by this successful run.

The refreshed-dependency retry47105863566 also passed Android and emulator with app2772/scene231/RTMP67, chat80, native3pass/3skip/0fail. It is superseded: final runtime adds active-workload thermal ranking (dormant higher profiles retain hysteresis but cannot consume active groups' thermal budget); focused regression now96PASS and full app2773PASS.

### Remaining acceptance boundaries

Physical Galaxy S25 Ultra checklist remains entirely **PENDING** in `DEVICE-CHECKLIST.md`: startup/game capture, 1080p60 and higher supported profiles, independent orientations/game edges, outgoing pacing and receiver FPS, audio/mic/permitted playback and AV drift, 30–60min endurance, real heat/recovery, minimize/resize/revocation/reconsent, network recovery, multigroup capacity and partial-failure isolation. No access to the owner's device assumed. Thermal policy currently adjusts bounded speculative depth only; automatic encoded-quality/profile adaptation is **not implemented or claimed**. Encoded profile changes are advisory; physical thermal benefit is unproven. Shared-GPU-wide stalls cannot be isolated by the bounded worker design. These limitations prevent an unconditional physical/performance or broader quality-adaptation completion claim.

### Separate subsystem census and native exclusions

Read-only evidence run47111365135 retrieves only final `current-junit.json` for the following explicit class-name selections. These are **overlapping selections of the full unit suites**, not additional tests and not equivalent to native/device subsystem validation. Exact selectors and class inventories are preserved in `evidence/delivery-subsystem-counts.json` and the evidence workflow.

| Selection | Tests | Failures/errors/skips |
|---|---:|---:|
| EGL/render/scene/mailbox | 1097 | 0/0/0 |
| Encoder/group/profile/routing | 104 | 0/0/0 |
| Thermal | 15 | 0/0/0 |
| AV/audio/clock/drift | 89 | 0/0/0 |
| RTMP/transport/multistream/delivery isolation | 97 | 0/0/0 |

Native passes: `IsolatedEncoderSurfaceTest.fencedPixelsAndBlockedPresentationDoNotStopSiblingOrProducer`, plus independent landscape/portrait resize/retire GPU scene tests in `DirectSceneGpuTest` and `DestinationSceneGpuTest`. Native assumption skips: `EncoderWorkloadStartupTest.portrait1440p60RepeatedStartStop`, `landscape1440p60RepeatedStartStop`, `landscapeAndPortrait1440p60ConcurrentAllocation`: emulator has no readable hardware surface AVC encoder supporting all requested sizes/rates/bitrates/named encoder. Nothing was lowered. Lossless raw native statuses/stacks preserved at `evidence/delivery-native-raw.txt`.

### Final repository reconciliation

Authorized branch remains `arena/335c0c6e-mobilegamingstreamer`; ordinary logical commits and pushes only, no force/reset/clean/rebase/branch switch. Prior `DELIVERY-STATUS.md` and tracked signing keys have zero diff against reconciled starting remote20e3b73. Runtime source after10ea1b0 has no changes; subsequent changes are evidence workflow/report/ledger only. Final evidence/documentation checkpoint is identified by `git log` and the branch remote, distinct from immutable APK source10ea1b0. Commit ledger and changed-path ledger capture the pre-documentation-checkpoint ancestry, avoiding a self-referential commit hash. Final push is followed by exact HEAD/upstream equality and clean-tree checks; results reported in delivery response. No release created; prior0.5.75 retained.
