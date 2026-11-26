# Dual-session lifecycle

Status: source implementation and JVM-verified model. **PHYSICAL DEVICE NOT VERIFIED.**
**YOUTUBE RECEIVER NOT VERIFIED.** This document does not claim that the dual-stream
integration is release-ready.

## Defects corrected

| # | Defect (source-verified) | Location | Correction |
|---|---|---|---|
| 1 | Overall LIVE published when only one feed was up after startup (`isLive = dualFullyLive && live > 0`). | `RtmpBroadcastService.recomputeDualAggregate` | Overall LIVE requires every output LIVE (`SessionOverall.LIVE`). |
| 2 | `update()` re-derived `live` from single-output flags (`primaryConfirmed`, `lastBitrate`) that the dual path never sets, overwriting the aggregate with "not live". | `RtmpBroadcastService.update` | In dual mode `update()` reads `dualOverallLive`. |
| 3 | A dropped transport only logged (`onDisconnect`); the output stayed LIVE in the model. | `DualOutputEngine.pipelineChecker` | Active output is failed (`TRANSPORT_FAILED`) and reported; deliberate stops and released engines are ignored. |
| 4 | One shared `dualCallbacks` instance with no session identity; late callbacks from released engines could act on the next session. | `RtmpBroadcastService` | `DualSessionGate` token per engine; `SessionScopedCallbacks` and every posted handler body re-check it. Invalidated on release and on refused start. |
| 5 | Outputs line and state extras came from the single-output primary/secondary, not the dual feeds. | `RtmpBroadcastService.publishState`, `currentOutputAggregate` | Dual feeds map to `OutputStatus` from the dual lifecycle. |
| 6 | No PARTIAL state; a partly live dual session had no honest, controllable status. | `FloatingStatus`, `StudioStatus`, `LiveDashboardModel` | `FloatingStatus.PARTIAL` ("PARTLY LIVE", stop control kept); partly-live messages count as running, never LIVE. |

## State model

Per output (`PipelineState`, unchanged): `IDLE → STARTING → CONNECTED → LIVE`, with
`FAILED` and `STOPPED` as terminal states for that output only.

Session (`SessionOverall`, derived by `PipelineSet.sessionOverall(startupComplete)`):

| Condition | Session state | Overlay / status |
|---|---|---|
| Empty set, or no output still active | `ENDED` | Stopped / "All outputs ended" |
| Every output LIVE | `LIVE` | "LIVE" (only state that sets `active`) |
| Startup completed once, at least one LIVE, not all LIVE | `PARTIAL` | "PARTLY LIVE", stop control, `active=false` |
| Otherwise (startup incomplete or no media yet) | `CONNECTING` | "Connecting, n of m live" / "Connected, waiting for media" |

Startup rule (unchanged): before every output has been LIVE once, the set is still
CONNECTING and a failed output rolls back the whole session.

## Before / after

- Before: one feed LIVE after startup could publish overall LIVE. In dual mode the
  final publish could also be "not live", because `update()` used single-output flags.
- After: overall LIVE requires both feeds. A feed that drops after startup moves the
  session to PARTIAL with the named count, and the surviving feed keeps running.

## Tests

- `capture/SessionLifecycleTest.kt` (new, 20 cases): overall rule, partial loss, stop
  versus failure, late callbacks, session identity, description content.
- `overlay/FloatingStatusTest.kt` (+5 cases): PARTIAL mapping, stop control, failure
  wording not read as ERROR, connecting dual session, LIVE only when active.
- Existing `PartialFailureReportingTest`, `DualStartupRulesTest` still pass.
- Mutation checks: partial reported as LIVE, stale-token acceptance, and no-fail on
  a dropped LIVE output each produced failures.

## Known limitations

- ~~**No automatic reconnect for dual outputs.**~~ **Fixed:** a transport drop
  after startup is retried on that output alone (`DualOutputEngine.retryPipeline`
  + `DualReconnectPolicy`), mirroring RootEncoder 2.8.1's own `RtmpStreamClient.reTry`
  (`shouldRetry` budget + `RtmpClient.reConnect(delay)`). Bounds: 5 attempts per
  episode with the shared path's backoff (2 s → 30 s); an episode ends on a
  successful connect. The encoder, EGL surface and sibling output are untouched;
  the retried output moves FAILED → STARTING and reports PARTLY LIVE until media
  flows again (`mediaReported` resets so LIVE can be re-earned). Exhausted
  budgets keep the honest PARTLY LIVE state; encoder, capture and internal
  failures are not retried (a socket dial cannot fix them). Startup still rolls
  back the whole session on a first failure (all-or-nothing rule unchanged).
- ~~In-app pill (`classifyBroadcastStatus`) shows CONNECTING (amber) for a PARTIAL
  session, not ON AIR.~~ **Fixed:** PARTLY LIVE is now its own `BroadcastStatusKind`
  (amber-warning pill in the top bar, PARTLY LIVE label on the Live page, a
  dedicated accessibility announcement), checked before the keyword classifier
  so a failed output's wording never degrades it to ERROR.
- **Dual sessions with a YouTube Direct output now run the Direct control plane**
  (`startDirectControlPlane` is called on the dual start path too), so WATCHING,
  VIEWS and the confirmed live start (TIME) receive real values in dual mode.
  Before this fix that worker started only on the shared encoder path.
- `promoteToLive` fires its callback outside `stateLock`. The service re-reads the model
  on every callback, so ordering cannot produce a LIVE that the model does not hold.
- `DualOutputEngine` and `RtmpBroadcastService` are Android-bound and are not exercised
  by the JVM harness. Their compile and behaviour are covered by Development CI and by
  device testing only (device testing not yet done).
