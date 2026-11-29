# Multistream Orientation & Realtime Fix — Audit Report

**Date:** 2026-11-29
**Branch:** `arena/df1184ea-mobilegamingstreamer`
**Fix commit:** `9b0e011` (parent: `0806996` audit doc, `5f719f1` baseline)
**Scope:** (1) different-orientation multistream (YouTube landscape + RTMP portrait), (2) the
receiver error *"Your encoder is sending data faster than realtime"*.

---

## 1. Executive summary

Two defects, both confirmed in source and both fixed, verified, and pushed:

| # | Symptom | Root cause | Fix |
|---|---------|-----------|-----|
| A | `Your encoder sending data faster than realtime` when running YouTube-landscape + RTMP-portrait | On socket recovery the transport flushed a multi-second backlog in a burst; video high-water mark allowed >1 s of media, audio kept queueing while video was withheld, and stale frames were flushed instead of dropped | Half-second watermark, `clearCache()` before keyframe request, audio gate while dropping |
| B | Mixed-orientation sessions: previews lie about what GO LIVE will do; portrait letterboxes; 3-output ceiling invisible before tap; `TooManyOutputs` message misleading | Previews did not run `DestinationRouting.route`; editor had no scaling control; `dualProfileOverride` forced `FIT`; legacy portrait migration seeded `FIT`; lanes footer optimistically claimed "each gets its own encoder" | Previews run the real router; editor gains Scaling control; vertical override stops stomping scaling; portrait migration seeds `FILL`; message reworded |

**Honesty note:** everything below is *code-verified and contract-tested*. Zero device evidence
(M02/M03 drill still pending) — the real YouTube + RTMP dual session must be re-run on hardware.

---

## 2. Issue A — "encoder sending data faster than realtime"

### 2.1 What was found

**Error text (exact, from upstream sources):**
> "Your encoder is sending data faster than realtime (multiple seconds of video each second).
> You must rate limit your live video upload to approximately 1 second of video each second."

Fires when media timestamps advance faster than wall clock — i.e. the receiver is handed
seconds of queued media in a fraction of a second.

**Root cause: recovery burst-flush (app-side backlog management).**

Evidence chain:

1. RootEncoder's RTMP sender writes frames as fast as the socket accepts; its internal queue
   holds up to 400 items (`/tmp/RootEncoder` 2.8.1, `app/build.gradle.kts:111`).
2. A stalled socket (typical on a dual-orientation session where one leg congests) fills that
   queue with several seconds of video **and** audio.
3. On recovery the whole backlog flushes at socket speed → receiver sees a multi-second burst →
   YouTube rejects with the exact error above.
4. The app's own `VideoBacklogPolicy` existed to bound this, but:
   - **`highWaterFor(fps)` allowed more than one second of media** (test asserted `high > fps`),
     so a stall could bank >1 s of video before the policy even engaged;
   - **audio kept queueing while video was withheld** — `sendAudio` had no gate, so the
     recovering socket also burst audio;
   - **stale frames were flushed, not dropped** — the `DROP_AND_REQUEST_KEYFRAME` branch
     requested a keyframe but left the queued stale media in the transport cache to flush on
     recovery; that flush *is* the burst.

**Exonerated (do not re-investigate):** RootEncoder 2.8.1 queue/timestamp/header code
(`RtmpHeader` extended-ts write, video/audio headers, `GlTimestamp`, `BaseEncoder.checkValidTimeStamp`,
`StreamBase.startSources`, `RtmpSender`) — all read in full, all correct. The epoch-offset theory
(constant offset between video pts and audio ts) was weakened: a constant offset is present on the
shared path too and does not change rate; it was **not** pursued as the cause. Known prior fixes at
`cd307bf` (MASTER §3.1) remain intact.

### 2.2 What was applied

**`capture/VideoBacklogPolicy.kt`**
- `highWaterFor(fps) = (fps.coerceAtLeast(1) + 47 + 1) / 2`
  → **54 items @60 fps** (half a second of combined video+audio media), not >60.
- `lowWaterFor = high/4` → **13**; `queueCapacityFor = 2×high` → **108**.
- `dropping` now `@Volatile` (written on drain thread, read on audio callback thread).
- KDoc updated to state the half-second contract and the audio-gate behaviour.

**`capture/OutputPipeline.kt`**
- `DROP_AND_REQUEST_KEYFRAME` branch: `runCatching { client.clearCache() }` **before**
  `requestKeyframe()` — stale backlog is dropped, the encoder restarts the reference chain,
  and recovery starts from an empty queue (no burst).
- `sendAudio`: `if (backlog.dropping) return` **before** taking the transport lock — a stalled
  output cannot bank audio that would burst out on recovery. The shared encode is untouched;
  only this output's copy waits.

### 2.3 Why this fixes the reported session

YouTube-landscape + RTMP-portrait is a **mixed session → two independent pipelines**. Each
pipeline has its own transport queue; the portrait leg (or landscape, depending on network)
congests, fills its queue, recovers, and bursts. With the fix: the queue can hold at most
~0.5 s of media before video stops; when it trips, the queue is **cleared** (not flushed) and
audio is gated; recovery resumes at a keyframe from an empty queue. There is no longer a
multi-second burst to reject.

### 2.4 Verification of Issue A

| Check | Result |
|---|---|
| `VideoBacklogPolicyTest` — `theWatermarksLeaveHeadroomForAudio` rewritten | asserts **54 / 13 / 108** exactly |
| `aLongStallCannotGrowTheQueuePastItsCapacity` (4 s stall sim) | passes as-is under new marks |
| New pin: audio gate order (`if (backlog.dropping) return` < `client.sendAudio(`) | in `RealtimeAndCaptureOwnershipStructureTest` |
| New pin: `clearCache()` inside drop branch, before `requestKeyframe()` | in `RealtimeAndCaptureOwnershipStructureTest` |
| Existing 6 realtime pins (pacing, resizeCache-before-connect, DROP-branch, etc.) | all survive |
| Python `test_multistream_hardening.py` (OutputPipeline pins) | pass |

---

## 3. Issue B — different-orientation multistream gaps

### 3.1 What was found (audit §4, reconfirmed)

1. **Previews did not run the router.** `outputPlanPreview()` built a plan string without calling
   `DestinationRouting.route`, and the OrientationLanesCard footer only showed
   `OrientationAssignment.evaluate()` conflicts. Consequences:
   - A **3-output mixed session** (over `MAX_INDEPENDENT_PIPELINES = 2`) showed the optimistic
     footer *"Both groups are in use, so each gets its own encoder and…"* — GO LIVE then refused
     with `TooManyOutputs`. The refusal was invisible before the tap.
   - **Capability refusals** (`UnsupportedOutput`) and invalid-profile refusals were also
     pre-tap-invisible on the lanes card.
2. **Portrait letterbox roots (three of them):**
   - The **editor had no scaling control** — only orientation/quality/fps/bitrate. A portrait
     profile stayed at whatever scaling it was seeded with, with no way to change it.
   - **`dualProfileOverride` forced `scaling = ScalingMode.FIT`** for the YouTube vertical feed,
     stomping any saved `FILL`.
   - **`migrateLegacySession` seeded portrait as `FIT`** (legacy session carried no scaling),
     so migrated portrait lanes letterboxed by default. (`OrientationAssignment.moveTo` already
     persisted `FILL` for portrait — the audit's "lane moves persist FIT" claim was wrong for the
     move path; these were the real roots.)
3. **`TooManyOutputs.describe()` was misleading** — it read as if every destination needed its
   own encoder, rather than stating the real rule: *mixed* sessions run at most
   `MAX_INDEPENDENT_PIPELINES` (2) at once; share one encoder (same output settings) or split
   sessions.

### 3.2 What was applied

**`MainActivity.kt`**
- `outputPlanPreview()` rewritten to run the **same router and same probe GO LIVE uses**:
  builds `DestinationRouting.Requested` per output (endpoints `= true` — endpoint readiness is
  owned by `computeGoLiveBlockReason`, the button gate), then
  `DestinationRouting.route(requested, capabilityProbe = { liveCapabilityProbe() })` (probe
  `lazy` — shared/single selections never list codecs). Returns `refusal.describe()` or
  `routed.describe()`. A refusal the tap would raise is now the line the user reads before the tap.
- `dualProfileOverride` vertical branch: **dropped `scaling = ScalingMode.FIT`** — geometry
  stays portrait (the feed's contract), scaling follows the saved profile (editor's `FILL`
  reaches the encoder).

**`AppShell.kt`**
- The lanes card now computes
  `routed = DestinationRouting.route(OrientationAssignment.toRequested(assignments, …))`
  and passes `conflict = evaluated.conflict?.describe() ?: routed.refusal?.describe()`.
  A 3-output mixed session shows the real `TooManyOutputs` refusal in the card's conflict slot
  (footer then reads *"Resolve the settings warning above…"* instead of the false claim).

**`StudioPages.kt`**
- `DestinationProfileEditorCard` gains a **Scaling** `ClayOptionGroup` (`FIT` / `FILL` / `CROP`)
  wired into the draft (`scaling` state keyed like the other fields, included in `draft` copy).
  Portrait framing is now user-correctable per destination.

**`capture/DestinationRouting.kt`**
- `TooManyOutputs.describe()` reworded:
  > "$count destinations are selected with different output settings, so each needs its own
  > encoder — but a mixed session runs at most $max at once (… over the limit). Stream the
  > extra destinations in a separate session, or give every destination the same output
  > settings so they can share one encoder."

**`destinations/DestinationProfileCodec.kt`**
- `migrateLegacySession`: portrait seeds **`FILL`** (matching `moveTo`), landscape stays `FIT`.

### 3.3 Verification of Issue B

| Check | Result |
|---|---|
| New pin: preview body contains `DestinationRouting.route(` + `liveCapabilityProbe()`; AppShell routes before `OrientationLanesCard(` | `ArenaIndependentDestinationsStructureTest` |
| New pin: editor contains `"Scaling"`; MainActivity contains **no** `scaling = ScalingMode.FIT` | `ArenaIndependentDestinationsStructureTest` |
| `DestinationProfileEditorTest.legacyPortraitGlobalSeedsAPortraitProfile` | now asserts `FILL` |
| `DestinationProfilePersistenceTest.portraitLegacySessionMigratesAsPortrait` | now asserts `FILL` |
| `DestinationRoutingTest` message pins (`Portrait B` in, `YouTube` out, count/max fields, `extraLabels.single()`) | all hold under new text |
| Describe-split tests (`Bound.describe` "own encoder" counts) | untouched, pass |
| Python pins (`remember(selected, state.destinationProfiles)`, `…toProfile()).copy(`, `onMatchSelectedOutputs = …`, `conflict != null ->`) | all intact |
| Structure pins: `capabilityProbe = liveCapabilityProbe()` (resolveDestinationPlan), `val built = LiveOutputPlan.build(pairs)` (resolveOutputPlan) | survive file-wide |

---

## 4. Full verification (all run **before** push)

| Suite | Result |
|---|---|
| JVM harness `/tmp/harness2.sh` | **2387 passed, 0 failed** — 201 test classes (baseline 2383 + 4 new pins) |
| 9 Python source suites (`test_*.py`) | **all pass** |
| `verify_release_readiness.py` | **pass** |
| `check_duplicate_imports.py` | **pass** (456 files, 0 duplicates) |
| kotlinc parse check — `MainActivity.kt`, `AppShell.kt`, `StudioPages.kt` (harness-excluded via import census) | **zero parse errors** |
| Python pin-string re-verification (fixed-string greps) | all pins present |
| Push | `0806996..9b0e011 → arena/df1184ea-mobilegamingstreamer` |

Harness coverage caveat: `is_excluded` drops androidx/com.pedro importers, so
MainActivity/AppShell/StudioPages/OrientationLanesCard/DualOutputEngine/OutputPipeline are
**structure-pinned, not compiled** by the harness; their pure dependencies
(`VideoBacklogPolicy`, `DestinationRouting`, `DestinationProfileCodec` + tests) execute.
Parse checks cover the syntax of the excluded files.

---

## 5. Files changed (commit `9b0e011`, 12 files, +162/−28)

**Main (7):**
- `capture/VideoBacklogPolicy.kt` — half-second watermark, `@Volatile dropping`, KDoc
- `capture/OutputPipeline.kt` — audio gate, `clearCache()` before keyframe
- `capture/DestinationRouting.kt` — `TooManyOutputs.describe()` reworded
- `destinations/DestinationProfileCodec.kt` — portrait migration seeds `FILL`
- `MainActivity.kt` — `outputPlanPreview` runs the real router; `dualProfileOverride` stops
  stomping scaling
- `AppShell.kt` — lanes footer runs the real router; import `DestinationRouting`
- `StudioPages.kt` — editor Scaling control; import `ScalingMode`

**Tests (5):**
- `capture/VideoBacklogPolicyTest.kt` — watermark test asserts 54/13/108
- `capture/RealtimeAndCaptureOwnershipStructureTest.kt` — +2 pins (audio gate, clearCache order)
- `ArenaIndependentDestinationsStructureTest.kt` — +2 pins (router previews, editor scaling /
  no FIT stomp)
- `destinations/DestinationProfileEditorTest.kt` — portrait migration asserts `FILL`
- `destinations/DestinationProfilePersistenceTest.kt` — portrait migration asserts `FILL`

---

## 6. What was deliberately NOT done (deferred)

- **pts epoch rebase** (renderLoop `System.nanoTime()` → session-relative): secondary; fixes
  queue *ordering* (audio sorts ahead of video in `PriorityBlockingQueue`), not the rate error.
  Shared path uses the same absolute clock and works; not required for this fix.
- **Same-profile merge inside mixed sessions** (would lift the 3-output ceiling) — audit §8.5.
- **Scene delivery on independent path / pre-tap warning** — audit §8.4.
- **`tools/jvm-harness/run.sh` repair** — using `/tmp/harness2.sh` wrapper.
- **Dead `DualOutputPlan.decide` deletion**, preview selector reselection parity,
  `liveSelectedProfiles` preview parity.

---

## 7. Remaining risk / next evidence needed

1. **Device drill M02/M03 (S25 Ultra):** same-profile pair, then landscape+portrait pair;
   record receiver-side behaviour. Specifically re-run the failing scenario:
   **YouTube landscape + RTMP portrait**, confirm YouTube no longer raises
   *"faster than realtime"*.
2. The realtime fix is a *burst bound*: if a socket is slower than realtime **indefinitely**
   (not just stalling), the stream still degrades by design (video withheld, audio gated) —
   that is correct live behaviour, not the error.
3. Preview `liveSelectedProfiles` vs saved-profiles parity and endpoint-owned MissingEndpoint
   on the lanes card are known minor deviations (endpoints intentionally owned by the GO LIVE
   gate).
