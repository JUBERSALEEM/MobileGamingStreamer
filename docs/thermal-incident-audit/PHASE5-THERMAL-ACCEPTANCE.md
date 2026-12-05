# Phase 5 — Thermal acceptance test plan

Companion to `PHASE6_MANUAL_DEVICE_TESTS.md` (functional) and
`PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md` (multistream behaviour). This document is the
**thermal** acceptance phase of the incident audit. It is the prerequisite for any claim
that the Phase 1–4 corrections actually reduce heating.

**Status: NOT STARTED — not executed on any device.** No physical-device evidence has been
collected. Every result below is a procedure to run, not a result. The automated checks
that passed (contract suites, build) establish code behaviour only, **not** lower heat,
lower energy, or sustainable gameplay plus multistreaming.

**Core safety rule: never deliberately overheat the phone.** Stop on discomfort, OS thermal
warnings, abnormal temperature rise, or manufacturer safety limits. This plan uses *matched
comparisons* — same workload, same duration, same conditions — to compare a baseline build
against a candidate build, not to drive the device into danger.

## What this phase must prove (and what it cannot)

Phase 5 must establish, for the **candidate build** (the Phase 1–3 commits on this branch):

1. **Matched thermal trajectory** — the candidate reaches a lower or equal device
   temperature than the baseline under the same matched workload, with the workload held
   constant so a cooler phone is not caused by less delivered work.
2. **Game frame times** — gameplay stays smooth (frame-time percentiles within an agreed
   band) while streaming, so any thermal improvement is not an equal-quality regression
   hidden as a lower FPS.
3. **Receiver output** — each destination still receives the requested resolution, FPS,
   orientation and audio; no silent quality downgrade.
4. **Energy/power proxies** — battery drain / power proxies over matched durations, with
   their limitations recorded (these are proxies, not direct watt measurements).

It **cannot** prove causation from source inspection alone. A cooler phone caused by lower
delivered FPS is **not** an equal-quality efficiency improvement. Any adaptive reduction must
be visible (the governor publishes its decision) and governed by the approved policy.

## 0. Baseline and candidate identity (Phase 0 carry-over)

Before any thermal run, record exactly which builds are being compared:

- **Baseline build**: the last-qualified APK before the Phase 1–3 changes
  (source `d223eb1`, SHA256 `46cbc2d1…2c000a`, version `0.5.77-debug`). Confirm the installed
  APK hash with `sha256sum` of the installed base APK if available, or the build attestation.
- **Candidate build**: the APK built from the exact pushed candidate commits on this branch
  (Phase 1 `384ff1b`, Phase 2 `2763c46`, Phase 3 `1ff2653` + T04 `9da1357`, Phase 4 T16 `3d8d0f3`).
  Build from the pushed source, never substitute an older APK. Record the candidate commit hash
  and APK SHA256.
- **Per-output settings**: record each destination's resolution, FPS, video bitrate,
  orientation, assigned scene, and whether the session used shared or independent encoders.
  These must be **identical** between baseline and candidate runs.

If the baseline APK is no longer installable or its hash cannot be confirmed, the matched
comparison cannot be made — record that honestly rather than comparing unverified builds.

## 1. Instrumentation and measurement setup

The candidate build already carries the Phase 3 diagnostic export. Use it.

1. **Enable the pipeline recording** on the candidate build during a stream. It captures,
   per 5-second sample: stage event rates, per-destination transport (packets, bytes,
   bitrate), capture health, thermal status/headroom, and — new in Phase 3 — the `workload`
   block (encoder group count, aggregate encoded pixels/s, total uplink, per-group detail).
2. **Record device temperature** with a non-intrusive method:
   - Ideal: a Bluetooth thermometer/logger placed on the device (the S25 Ultra's back),
     sampled every 10 s.
   - Acceptable proxy: the OS thermal status is an enum (not Celsius); pair it with the
     `currentThermalStatus` and `getThermalHeadroom` already exported, and note that status
     is a band, not a temperature.
   - **Do not** use a root shell to read SoC temperature unless the device is yours and you
     accept the risk; record which method was used.
3. **Record game frame times**: capture gameplay frame-time percentiles (P50/P95/P99) for
   the game under test, with streaming on vs off, to confirm smoothness is preserved.
4. **Record receiver output**: confirm each destination's received resolution/FPS via the
   server side (nginx-rtmp `stat.xml`/log, or YouTube stream health) — this is the only
   real proof that no quality was silently downgraded.
5. **Record energy proxy**: battery percentage before/after each matched run, plus any
   available per-process battery stats. State that this is a proxy, not a direct power
   measurement.

## 2. Matched comparison protocol

Each comparison is a **pair**: one baseline run, one candidate run, identical conditions.

**Matching rules (all must hold for the comparison to be valid):**
- Same device, same ambient temperature range, same orientation (landscape).
- Same game, same in-game settings, same resolution and refresh.
- Same output configuration: same destinations, same per-output resolution/FPS/bitrate,
  same orientation, same scene composition (including the two still-image layers from the
  incident).
- Same Wi-Fi network and upload conditions.
- Same duration (default 10 minutes, matching the incident window; extend to 20 only if safe
  and the device remains within limits).
- **Not charging** during the run (matching the incident conditions).
- Cool-down between runs: let the device return to a baseline temperature before the next
  run; do not stack hot runs.

**Pass criterion per comparison:** the candidate's peak/mean device temperature is **equal
or lower** than the baseline's, AND the game frame-time percentiles remain within the
agreed smoothness band, AND every destination receives its requested output (no silent
downgrade). A candidate that is cooler *because* it delivered fewer frames does **not**
pass — check the receiver output and the governor's published decision.

**Stop conditions (any one):** user discomfort, OS thermal warning/status ≥ 5, abnormal
temperature rise, or manufacturer safety limit. Record the run as stopped and the reason.

## 3. Test matrix

Run the matrix below. Each cell is one matched comparison (baseline vs candidate). Record
the observed temperatures, frame times, receiver output and energy proxy for both builds.

| # | Workload | Outputs | Duration | What it tests |
|---|----------|---------|----------|---------------|
| T5-1 | Game at steady 60 FPS, single destination | 1 × 1440p30 YouTube | 10 min | Baseline thermal cost of the incident's single-output shape; verifies T02 cap does not fire when not needed |
| T5-2 | Same as T5-1, but candidate | 1 × 1440p30 YouTube | 10 min | Matched candidate; confirms no regression when no pressure |
| T5-3 | Game + two still-image layers (incident scene), two destinations shared encoder | YouTube + custom RTMP, both 1440p30 landscape | 10 min | **The incident shape.** Baseline: reproduce the heat. Confirms T02/T14/T18 apply to this configuration |
| T5-4 | Same as T5-3, but candidate | same | 10 min | Matched candidate; the primary thermal-improvement comparison. Check receiver output unchanged, game frame times preserved |
| T5-5 | Two independent encoders (different resolution/orientation) | YouTube 1440p30 landscape + RTMP 1080p30 portrait | 10 min | Independent-encoder cost; confirms T18 grouping change and T06 aggregate metrics are visible and correct |
| T5-6 | Same as T5-5, but candidate | same | 10 min | Matched candidate; independent-path thermal comparison |
| T5-7 | Sustained severe-pressure simulation (if safe and the device allows reaching status 3 without danger) | single 1440p30 | 10 min | Verifies the T02 cap actually reduces encoded cadence under sustained severe pressure (governor decision visible in export), and that the phone cools rather than worsens |

**T5-3/T5-4 are the headline comparison** — they reproduce the user's incident configuration
and test whether the Phase 1–3 corrections reduce heat under it.

## 4. What to record for each run

For every run, capture and keep:

- Build identity: commit hash, APK SHA256, version.
- Per-output config: resolution, FPS, bitrate, orientation, scene, shared/independent.
- Device temperature trajectory (timestamped samples).
- Game frame-time percentiles (P50/P95/P99) with streaming on.
- Receiver-side received resolution/FPS for each destination (server evidence).
- The diagnostic export JSON (contains the `workload` block and governor decisions).
- Battery before/after (energy proxy) and the proxy method used.
- Any thermal-status/headroom observations and the measurement method.
- Stop conditions encountered, if any.

## 5. Profile matrix across device classes (T06)

The audit requires a **recommended / unverified / unsupported** matrix across device
classes. This is a planning artifact — every entry is **unverified until Phase 5 runs it**.

**Device classes** (by encoded-pixel headroom, not by brand):
- **Class A — flagship (e.g. S25 Ultra)**: high encoded-pixel headroom, 2K/60 capable in
  principle.
- **Class B — mid (e.g. Pixel 7 / Galaxy A5x)**: moderate headroom.
- **Class C — budget (e.g. Galaxy A1x / Redmi A)**: low headroom, thermal-limited.

| Output shape | Class A (flagship) | Class B (mid) | Class C (budget) |
|--------------|-------------------|---------------|------------------|
| 1 × 1440p30 shared | **Recommended** (pending T5-1/2) | **Unverified** (run to confirm) | **Unverified** — may be thermally heavy; verify before use |
| 2 × 1440p30 shared (incident shape) | **Recommended** (pending T5-3/4) | **Unverified** | **Unsupported** unless a shorter/lower-FPS run passes |
| 1 × 1440p60 | **Unverified** (high pixel rate) | **Unverified** | **Unsupported** without a passing soak |
| 2 × independent (1440p30 + 1080p30) | **Unverified** (pending T5-5/6) | **Unverified** | **Unsupported** (aggregate pixels/s too high) |
| 1 × 1080p30 | **Recommended** | **Recommended** (pending) | **Recommended** (pending) |
| 1 × 720p30 | **Recommended** | **Recommended** | **Recommended** |

**Matrix rules:**
- "Recommended" means the shape is the lowest-risk starting point and has passed or is
  expected to pass; it is **not** a thermal guarantee until Phase 5 confirms it.
- "Unverified" means plausible but untested on that class — run Phase 5 before relying on it.
- "Unsupported" means the aggregate encoded-pixel rate is expected to exceed the class's
  sustainable envelope; the app should not silently allow it. **Do not** enable
  manufacturer thermal-limit overrides or conceal quality reductions to make it work.
- The matrix is a planning guide across device classes; the **user's actual device** (S25
  Ultra, Class A) is the one that must be verified by T5-3/T5-4.

## 6. What a passing Phase 5 requires

Phase 5 is **not passed** by the contract suites. It passes only when, on the real device:

1. The matched comparison T5-3/T5-4 shows the candidate is **equal or cooler** than the
   baseline under the identical incident workload, with **no silent quality downgrade**
   (receiver output confirms the requested resolution/FPS/orientation).
2. Game frame times stay within the agreed smoothness band with streaming on (no
   equal-quality regression).
3. The governor's published decisions are visible in the diagnostic export and match the
   expected policy (T02 cap fires under sustained severe pressure; T03 forecast
   constrains the encoded target).
4. No run hit a stop condition (or, if one did, it is recorded honestly and the run is not
   counted as a pass).
5. The profile matrix is filled in with observed results, replacing "Unverified" with the
   measured outcome or "Unsupported" where applicable.

Until then, the Phase 1–4 corrections are **source-verified and contract-verified only**,
and no claim of reduced heating may be made.
