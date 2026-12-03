# Phase 4.8 — execution ledger

Status: IN PROGRESS; no completion claim.

Starting checkout: current authorized branch `arena/335c0c6e-mobilegamingstreamer`, local HEAD `e1dc6cb372e28c9e91da9b5d046bc623487db47f`, substantial apparent dirty state. Fetched remote HEAD `20e3b7383c25ddc12ca57f11b8cc9b5ecec66a04`, descendant of local HEAD. Every fetched remote tracked blob matched workspace bytes (zero differences). Seeded exact remote index without writing workspace bytes and fast-forwarded; all 1,271 initial file SHA256 identities preserved. Original previous delivery/report unchanged. Evidence under `evidence/`.

Original candidate source `ad6752cd9a39a0948ec65d33c21c7f8598f72c8d`, 0.5.77-debug/code88. Original failing CI run47084479981 has app2744 tests/1failure. Complete original JUnit retrieval is being performed on the authorized runner because sandbox artifact redirects are outside allowed hosts. Do not infer a root cause from the failing test name alone.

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
