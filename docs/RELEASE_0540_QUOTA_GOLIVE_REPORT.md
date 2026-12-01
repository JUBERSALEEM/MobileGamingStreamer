# 0.5.40 Controlled Implementation — Quota Correctness + GO LIVE + Chat Hardening

**Branch:** `release-0.5.40-quota-golive` (cut from release commit `9430975`, pushed)
**Version:** 0.5.40 / vc47 — **untouched**. Release `v0.5.40-release.634` — **untouched**. Nothing published.
**Dev source:** `7a8c539` (implementation SOURCE only; unrelated history never merged).
**Backup references:** `backup/release-base-9430975`, `backup/dev-7a8c539`.

## Commits (one per phase, independently verifiable)

| Phase | Commit | Scope |
|---|---|---|
| 1 | `6d5c3b2` | Live write costs 50→1 (official 2026-11 calculator), provisioning comments, all quota pins re-freshened |
| 2 | `11923e1` | Unified daily accounting: Pacific-midnight ledger, partitions 600/400/8,400 = 9,400 < 10,000 |
| 3 | `b8823ba` | Telemetry-paced stats 60s/120s/manual, first poll 10s, backoff 90s, quota latch 300s, actualEndTime external-end, per-cycle lifecycle poll retired |
| 4 | `7edc31e` | Strict live-stage resolve, 600s idle cadence, gateway recovery, chat freshness 20s default (30/60 selectable, 5s explicit-only), wait = max(server, user) |
| 5 | `c2fdf98` | P0 GO-LIVE state machine: GoLivePhasePolicy + 12 MainActivity sites, persisted failure record, overlay + Studio phase line, STOP-before-start gap closed |
| 6 | `7f603a7` | Dashboard parity: LIKES pill element, quota trio, daily device estimate, stats-age/stale, REFRESH STATS |

## Test evidence (local JVM harness; TEST TYPE: UNIT + SOURCE-INSPECTION)

- Final: **2305 passed, 0 failed** (187 test classes). Baseline when the dev harness was first run against `9430975`: main compilation failed (release's pure files reference census-excluded classes); after documented compile bridges + dev's dual-path resolvers: 2242+11 failures → all fixed by re-pinning or porting dev fixes, none deleted, no assertion weakened.
- New/ported test files: `GoLivePhasePolicyTest` (17), `YouTubeSessionTelemetryTest`, likes tests in `DirectStatsTest`, strict-resolve + gateway suites (`YouTubeChatApiTest`, `ChatRecoveryPolicyTest`), freshness policy pin, idle-cadence pin, `DirectQuotaReserveTest` (partition semantics + collective-ceiling pin 9,400), `DirectStatsBackoffTest` (rewritten to the new pacing), `FloatingPillLayoutTest` (8-element contract), Studio/FloatingStatus P0 tests.

## Recalculated six-hour budget (official costs, PT-midnight)

| Partition | Ceiling | Justification (6 h session) |
|---|---|---|
| Chat ledger | 8,400 | 20s default freshness ≈ 5,400 poll units + sends (~720 worst) + reconnect margin |
| Direct control plane | 600 | Honest need ≈ 30–120 (worst fresh provision = 5); ≥5× headroom |
| Viewer stats | 400 | 60s NORMAL = 360; cap ≈ 6 h 40 m continuous |
| **Total** | **9,400** | < 10,000 with 600 headroom (thumbnails.set & friends); pinned by `thePartitionsSumInsideTheSharedGooglePool` |

`quotaExceeded` from the API stays terminal-for-day and authoritative; all device figures are labelled estimates, never Cloud Console measurements. The 5 s compatibility cadence halts chat locally after ~2 h 20 m — surfaced honestly.

## Integrity checks

- appId, debug keystore, version 0.5.40/47, all five workflow files: byte-identical to `9430975`.
- No secrets in the diff (only key-material-free status strings; existing diagnostics rules preserved).
- Existing theme engine (palettes/materials/inspector) untouched: dashboard LIKES cell uses release's own glass styling; the phase line uses release's palette symbols.

## Deliberately NOT ported (outside the approved phase list — flagged, not silently skipped)

1. **Verify-loop hardening** (transition budget spans the window, skips don't consume budget, send-stall fail-fast) + its `DirectLiveVerifyStructureTest` — dev-side reliability-cycle change to `startDirectLiveVerification`. Release still runs the original 5-attempt window. Candidate for a follow-up approval.
2. **Studio discovery + metadata enrich** (`listActiveBroadcasts`, `enrichBroadcast`, `VideoMetadataPlanTest`) — production code not in the approved phases.
3. **GoLiveAuthContinuation abstraction** + its test — release uses its own `YouTubeAuthActivity` flow; the P0 policy covers the same failure modes phase-side.
4. **Master-prompt / dual-output / scene-undo tests** — pin dev-only UI/engine architecture that release intentionally does not have (excluded by scope).

## Pending (NOT verified — stated plainly)

- **Gradle/CI compile validation: PENDING.** The JVM harness cannot compile the Compose/view files (`MainActivity`, `StreamControlCentre`, `AppShell`, `FloatingControlService`, `LiveDashboardView` are census-excluded). Their P5/P6 wiring is pattern-ported from proven dev code but is only compile-checked by Gradle. The branch name matches no workflow trigger (`android-build.yml`: main/fix pushes, PRs to main, manual dispatch; `dev-ci.yml`: `arena/**` only). No CI was dispatched manually, per the standing constraint. Options: open a PR to main, or an explicit approval to run `Android CI and APK Release` via `workflow_dispatch` (read-only; never publishes).
- **Device tests (A–H) and the P0 GO-LIVE device trace: PENDING** — no S25 Ultra available in this session; nothing here is device-verified.
- **The 9,945-unit incident: still OPEN/UNVERIFIED.** This work changes the structures implicated (chat idle/strict resolve, stats pacing, honest ledgers) but no Cloud Console measurement has been taken; ledger numbers are device estimates by definition.
- **Runtime verification of the new surfaces** (phase badges under a real failed GO LIVE, footer estimate line, REFRESH STATS) — source-inspection + unit level only.
