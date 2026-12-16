# Phase 08 — production-path benchmark results (measured locally)

**Source:** `tools/phase08-benchmark/Benchmark.kt` (pure JVM; compiles the same
production-source list as the harness; runs the real `ActiveWorkloadSummary`,
`AdmissionDecision`, `OutputFrameMailbox`, `EncoderGroupPlan`, `SessionAdmission`
paths).
Measurement source: this sandbox's JVM on a Linux container, local timings —
not a device, not a codec, not a transport, not an emulator.
Re-run any time with:

```
MGS_KOTLIN_TOOLS=<tools> python3 tools/jvm-harness/run-pipeline.py   # tests (769 green)
MGS_KOTLIN_TOOLS=<tools> python3 tools/phase08-benchmark/run-benchmark.py
```

## Scenario results (exact output)

| # | Scenario | Groups | Configured px/s | Measured px/s | Notes |
|---|---|---|---|---|---|
| 1 | single-1080p60 | 1 | 124,416,000 | 124,416,000 | 1920×1080×60; local progress 60 fps |
| 2 | two-identical-1080p60 | 1 (shared) | 124,416,000 | 124,416,000 | paid once — shared encoder group |
| 3 | two-incompatible (1080p60 + 720p30) | 2 | 152,064,000 | 152,064,000 | independent groups: 124,416,000 + 27,648,000 |
| 4 | mixed (2 shared 1080p60 + 1 independent 1440p30) | 2 | 235,008,000 | unmeasured | one group unmeasured → no fabricated total |
| 5 | resolution-fps-change (720p30 → 1080p60) | 1 | 124,416,000 | 124,416,000 | join/leave/change path fires explicit deltas |
| 6 | reconnect-epoch-invalidation | 1 | — | — | stale frame never presents after epoch bump |
| 7 | replacement-join-leave | 1 | 124,416,000 | unmeasured | explicit added/removed change sets |
| 8 | slow-destination-isolated | 2 | — | — | healthy sibling presents 100/100 frames; slow mailbox blocks, never queues |
| 9 | admission-verdicts | 2 | — | — | verified / conservative / unverified / refused all reachable |
| 10 | summary+admission latency | — | — | — | ~49 µs/op (avg of 2,000 iters) across 1 regroup + 1 decision |
| 11 | eight-destinations-grouping | — | — | — | 18 ms per 1,000 calls (~18 µs/call) |
| 12 | pre-start-admission | 2 | 152,064,000 | unmeasured | group-join-aware batch projection; no verified claim pre-start |
| 13 | live-join-revalidation | 2 | 152,064,000 (projected after join) | unmeasured | fresh-measured aggregate + incremental projection; new encoder group |
| 14 | duplicate-id-admission | — | — | unmeasured | duplicate destination ids refused before any accounting (UNSUPPORTED) |
| 15 | concurrent-reservation | 1 | — | unmeasured | `JoinReservationRegistry` identity-fence; held bound enforced; double-release rejected; release-all clears; retry after release |

## What these numbers mean (and do not)

- Pixel/uplink totals are the pure-component semantics of configured vs measured
  workload. They are not byte-rate, not codec counters, not receiver quality.
- Scenario 12's configured total (152,064,000) is the batch projection, not a
  verified session: the projection cannot claim runtime evidence before the
  session starts, and the batch is unmeasured by construction.
- The latency figures are JVM wall-time on the sandbox CPU, single-threaded,
  with GC warm. Real devices will differ. Nothing here is a device claim.
- Scenarios 13/15 show the live-join admission path (fresh-measured aggregate +
  incremental projection) and the identity-fenced reservation registry. Scenario 15
  proves the reservation bound is enforced under 8 concurrent racers, a released token
  cannot be released again, release-all clears every slot, and a later attempt
  always gets a fresh reservation.
- Scenarios 10/11 show the accounting/admission path is cheap enough to run per
  join/leave/profile-change/recovery event — it is not per-frame, and the
  render owner still performs the real measurement work.
- Scenario 8 shows the bounded mailbox contract: 2-slot capacity, explicit
  backpressure, sibling unaffected — simulated synchronously, not over a live
  socket.

## NOT measured here (NOT done)

- Real encoder throughput per resolution/FPS on a physical device.
- Real socket-write rates and receiver-observed frames.
- End-to-end startup/join/recovery latencies over an emulator.
- Thermal/memory behavior (needs a physical device with real ASI).
