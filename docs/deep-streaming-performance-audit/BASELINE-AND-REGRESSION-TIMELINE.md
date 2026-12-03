# Baseline and regression matrix

## Identity
Recorded user-known-good 0.5.75 source `592cefac6c81288eb918d2a1f0b05a337ad90c39`; compared 0.5.76 source `7cdba514bb4cb7ab38850b7f3f521b9c2bb4d200`. Recomputed `DualOutputEngine.kt` SHA256 at BOTH: `05e8991e8cf77b69bc1875eb30a893ca53f3128913635f6bf96d0c367fd22382`. Saved source-history and diff census in evidence/. Version0.5.77/code88 identifies multiple different binaries: exact installed SHA is required.

| Change | Previous → new / intent | Ownership/lifecycle consequences and failure hypothesis | Evidence / disposition |
|---|---|---|---|
| 0.5.75→0.5.76 | Scene-model/editor changes; capture engine unchanged | Indirect scene workload interaction possible; direct changed capture code cannot explain interval | Identical engine hash; not enough to exclude service/scene/device differences. No proven regression commit |
| fa2adbc preservation checkpoint | Restored resize-aware capture/service changes represented on current branch | Callback-driven setDefaultBufferSize+VD.resize, same endpoint; invalidates latched-frame flag. Preexisting in recorded 0.5.75 blob | Blame marks preservation, NOT original introduction. Do not misidentify checkpoint as first defect |
| 41a02a4 | Initial-frame error → distinct resize-no-frames error; lifecycle events | Failure attribution improved, no producer lifecycle repair | Retain; historical report explicitly says root cause unproven |
| 0b6bd53 + df58412 | Sequential encoder window swaps → bounded RGBA shared-texture presentation worker | Extra copy/fences/storage; removes CPU swap wait from capture owner; shared GPU can still block | Native sibling test passes preceding candidate; predates neither original incident nor baseline. Retain pending device profiling |
| 4a50790 and grouping follow-ups | Per-output codecs → complete-compatible real codec groups | Group codec failure intentionally shared; destination transport remains separate | Strict keys/routing tests; actual hardware concurrency pending. Retain, no throughput claim |
| ebec84c,5ca520b,8421193 | Fixed speculative depth → per-output OS+workload hysteresis | Dormant/reconnecting groups retain history; only active workload ranked; encoded quality unchanged | Policy tests; no heat measurement. Retain, benefit unproven |
| Existing renderLoop deadline renewal | Each resize resets wait start regardless of acquisition | Repeated resizes hide indefinitely stalled source | Source-proven; corrected in cef7f6a, three regression tests |
| Latest CI class selection | GPU/codec-only → include real projection startup and repeated VD resize | Previously no authoritative current capture lifecycle coverage | Corrected in cef7f6a; exact-source CI pending |

First likely source change responsible for the PHONE missing-frame issue: UNESTABLISHED. Need installed SHA and redacted incident trace. No historical build is labeled physically verified solely from release name or reports.

## Rejected apparent regression: synthetic fallback request on Android15

Run47125133006/source6f2bc72 retained and traced a failing resize assertion: the static test expected960x540, but its own trace showed `resize_applied source=2400x1080 sizeGeneration=4` followed by `first_frame_after_resize`, acquisitions5→6, increasing producer timestamp, visible=true, Surface valid, engine running. The moving-source arm passed. This rejects the interpretation “that test observed no capture frames”: it observed fresh frames after Android superseded a synthetic fallback size. Production service does not issue fallback display-size requests onAPI34+. Native tests now drive real Activity orientation/content callbacks onAPI34+, retain exact explicit-size assertions on earlier versions, require the projection requester and a matching-orientation applied resize then fresh acquisition within the SAME7s deadline. Historical failure retained, not relabeled green.

| Confirmed source hazard | Previous → corrected behavior | Evidence / confidence |
|---|---|---|
| Pending notification discarded on resize (already in0.5.75 engine blob) | Clear pending boolean and freshness together → preserve pending for draining, invalidate acceptance via arrival-sequence boundary | Actual-rotation run47128850713 trace has pending arrival19/acquisition18 before reset, then no acquisition after applied size. Source guarantees discarded signal, conditional on a pending buffer; deterministic gate tests cover acceptance. Native post-fix pending. High confidence source hazard; not proven sole phone cause or original first-regression commit |

### First TRACKED introduction, verified against parent

`git diff fa2adbc^ fa2adbc -- DualOutputEngine.kt` introduces applyPendingCaptureSize, its pending-flag clearing, and resize-driven fresh-frame deadline renewal/early-continue path. Exact diff retained in evidence/first-tracked-resize-change.diff. Thus **fa2adbc92628f9793f6d7637f2f9739450ed89e9 is the first tracked introduction of these specific hazards on this ancestry**. It is a preservation checkpoint of earlier workspace edits, so original authoring time and ownership are not inferred. `git merge-base --is-ancestor fa2adbc 592cefa` succeeds: the recorded0.5.75 source ALSO includes it. This refines the earlier preservation caveat: tracked-introduction commit known; first PHONE manifestation/regression commit still unknown. A build reported working can contain a timing-dependent latent defect.
