# Part E (N-Output Multistream) + P1–P4 — Audit Report

Branch: `arena/239daa25-mobilegamingstreamer`. All batches below are
committed, pushed, JVM-harness green, and CI green (Android CI + APK
Release, Development CI).

| Batch | Commit | CI (Android / Dev) | Harness |
|---|---|---|---|
| 2a engine | `180e137` | green / green | 1444 / 0 |
| 2b service | `9959d30` | superseded-cancelled / green | 1451 / 0 |
| 2c activity | `2c26463` | green / green | 1457 / 0 |
| 2d chat | `fd012f5` | green / green | 1473 / 0 |

> Scope note: the harness (115 test classes) pins pure logic,
> state machines, worker behavior with fakes, and source-structure
> contracts. It cannot drive MediaProjection, the encoder, the
> network, Play services, or the Keystore. Everything under
> "Needs physical testing" below is genuinely unverified.

---

## 1. What was fixed / built

### Batch 2a — Engine: N-output fan-out (`180e137`)

- `MultiRtmpStream`: dynamic extra-output registry
  (`CopyOnWriteArrayList`) with add/start/stop; codec-config,
  SPS/PPS, and frame fan-out extended to extras. Primary and
  secondary paths byte-identical to before; still one encoder.
- `ExtraOutputSlot`: pure-JVM output slot (own router, recovery
  driver, health, retry budget, confirmation) generalizing the
  secondary's semantics to outputs #3+.
- Tests: 16 behavioral tests over the real slot state machine;
  the fixed-client pin stays at exactly two.

### Batch 2b — Service wiring: P2 / P3 / P4 + extras (`9959d30`)

- **P2 (STOP-before-START race):** a STOP with no live session arms
  `stopLatch`; a racing START aborts with `STARTUP_CANCELLED`
  instead of launching a cancelled session. A STOP that tears down
  a real session never arms (a later GO LIVE is explicit, not a race).
- **P3 (scene source):** `VideoSourcePolicy.shouldUseSceneSource`
  — explicit scene extra wins, zero specs means capture-only, else
  the pristine-Starter short-circuit: an untouched default scene
  keeps today's direct capture path; only an edited scene (or an
  explicit scene request) routes through the scene compositor.
  Silent-compositor fallback retained underneath.
- **P4 (quota settlement):** provisioning spend now settles —
  the service refunds quota on the paths that used to leak it,
  with a `refund=` diagnostics seam. Activity side landed in 2c.
- **Part E end-to-end (service):** `EXTRA_EXTRA_STREAM_URLS/LABELS`
  validated under the N4 loud rule (a bad URL refuses the whole
  start — never a silent degrade to fewer outputs), per-slot
  failover, N-output aggregate status (`KEY_EXTRA_OUTPUTS_LINE`),
  notification aggregate, `stopExtraSlots()` on stop/destroy.

### Batch 2c — Activity: P1 gate, handoff, store (`2c26463`)

- **P1 (provision-after-STOP):** every GO LIVE mints a startup
  generation (`StartupSessionGate`); STOP cancels it first via the
  new `onStopLive()` (sinks provisioning thread, consent wait,
  pending state, provisioned keys), so a late provisioning or
  consent completion can never launch a session the user cancelled.
  Mic-denial and consent-denial also cancel the generation.
- **P4 (activity side):** provisioning settles through
  `directRefund`, mirroring the service.
- **Handoff:** resolves `orderedOutputs` generically
  (primary / secondary / extras); single/dual selections reproduce
  the historical handoff exactly. The pristine-default flag travels
  to the service for P3.
- **Destination store:** custom RTMP records (key-free prefs
  codec) + multi-select `LiveSelection`, with one-time legacy
  migration (legacy server → `default` record; the legacy vault
  slot stays authoritative for it). Key material now sinks on all
  five startup exits (pin: handoff, both denials, STOP, stale
  completions).
- Key-sink pin evolved 2 → 5 sites (mandated by P1; all other
  assertions kept).

### Batch 2d — Chat session window (`fd012f5`)

- `ChatSessionMode`: the RTMP session window bound at session start,
  cleared at stop/destroy. A Direct leg **or** any YouTube ingest
  URL among the outputs bridges YouTube (so legacy manual-YouTube
  setups keep resolving chat); anything else is custom-only.
- **YouTube-no-bridge:** under a custom-only window the provider
  parks broadcast resolution *before* any quota spend — honest
  "No YouTube destination in this session." state, zero `mine=true`
  calls. The park gates resolution only: a live chat keeps polling,
  and the mode survives stop/start so a revive mid-session re-parks.
- **Self-resolving Twitch:** deliberately mode-independent — IRC
  joins its own channel via its own token validation in every
  session shape. Pinned structurally so no future change can gate it.
- Real bug caught by the new tests during this batch: the park
  latch survived worker restarts and would have stuck surfaces on
  CONNECTING after a revive; new worker runs now reset the episode.

---

## 2. Needs physical testing (device gates)

General: every gate below needs a real device (or at minimum an
emulator with Play services + Keystore + reachable RTMP ingests).
Gates marked **BLOCKED on 2e** need the destination-management UI,
because extras are engine-ready but currently unreachable from the UI
(the legacy mapping yields at most 2 outputs).

### 2a engine gates

- [ ] **E-ENG-1** — 3+ simultaneous RTMP publishes from one session
  (needs 3 ingest endpoints): all outputs receive keyframes + audio,
  no second encoder spins up (CPU/thermal sane). **BLOCKED on 2e.**
- [ ] **E-ENG-2** — Late-joining extra output gets SPS/PPS +
  codec-config and decodes from the first frame. **BLOCKED on 2e.**

### 2b service gates

- [ ] **E-SVC-1 (P2)** — STOP with no live session, then an
  immediately-racing START: start aborts as cancelled, no session
  launches, no zombie socket. Timing-dependent; try on-device and
  on a slow/loaded device.
- [ ] **E-SVC-2 (P3)** — Untouched Starter scene: session runs the
  direct capture path (no compositor overhead / behavior change).
  Edited scene (or explicit scene extra): routes through the scene
  source. Needs scene editing + device encoder.
- [ ] **E-SVC-3 (P4)** — Real provisioning round: quota ledger
  spends on success and refunds on the failure/cancel paths; watch
  the `refund=` diagnostics line. Needs a linked YouTube account.
- [ ] **E-SVC-4** — Invalid extras URL refuses the whole start with
  INVALID_SETUP (no partial session). **BLOCKED on 2e**
  (or drive via `adb` intent with `EXTRA_EXTRA_STREAM_URLS`).
- [ ] **E-SVC-5** — Extra-output failover/reconnect on a real
  network (kill one ingest mid-session): slot recovers or fails
  loudly, session + other outputs continue, aggregate status and
  notification stay truthful. **BLOCKED on 2e.**
- [ ] **E-SVC-6** — STOP and process-destroy tear down all slots:
  no leaked sockets/threads, no callbacks after death.

### 2c activity gates

- [ ] **E-ACT-1 (P1)** — STOP while provisioning (throttle the
  network to widen the window): no session launches when
  provisioning completes; keys sunk; status returns to stopped.
- [ ] **E-ACT-2 (P1)** — STOP while the projection-consent picker
  is open, then grant: no session launches.
- [ ] **E-ACT-3** — Mic-denial and consent-denial: provisioned keys
  cleared from memory, honest status, next GO LIVE provisions fresh.
- [ ] **E-ACT-4 (migration)** — Upgrade install with a saved legacy
  server: first launch migrates it to the `default` record once;
  legacy GO LIVE behaves exactly as before (server/key/wording).
- [ ] **E-ACT-5** — Full handoff on device: projection → service
  starts with primary/secondary (+ extras when 2e lands).

### 2d chat gates

- [ ] **E-CHT-1** — Custom-only session (no YouTube leg): YouTube
  chat shows "No YouTube destination in this session.", and the
  `quota_spent` note does not move while parked. Needs a linked
  YouTube account. (Exercisable today with a custom-URL legacy
  setup — no 2e dependency.)
- [ ] **E-CHT-2** — YouTube session: provider resolves and polls as
  before (no behavior change); legacy manual-YouTube-URL setup
  also still resolves.
- [ ] **E-CHT-3** — Twitch chat works identically in YouTube,
  dual, and custom-only sessions.
- [ ] **E-CHT-4** — STOP unparks: provider resumes resolving
  within ~60s; no stuck CONNECTING across stop/start cycles.

### Cross-cutting

- [ ] **E-E2E-1** — Dual session (YouTube + manual) end-to-end on
  device: both live, chat on both, STOP clean. (Regression: must
  behave exactly as pre-Part-E.)
- [ ] **E-E2E-2** — Battery/thermal spot-check on a 10+ minute
  multi-output session.

---

## 3. Where the other audit docs live

- `docs/N_MULTISTREAM.md` — Phase N dual-stream track (pre-Part-E;
  N1–N6). Still the reference for the two-output core.
- `docs/M_VISUAL_QUALITY.md` — Phase M visual track.
- `docs/ROADMAP.md` — Phase L/M/N checklists with the older device
  gates (predates P1–P4/Part E; the gates in §2 above supersede it
  for this work, they do not replace its per-phase acceptance).
- `docs/*_INVESTIGATION.md` — root-cause investigations (APK
  install, BGMI continuity, dual capture).
- Harness: `tools/jvm-harness/run.sh` — the reproducible,
  no-device verification path (1473 tests at `fd012f5`).

## 4. Repair batch (after device report: manual OK, chat OK, YouTube GO LIVE fails)

| Commit | Fix |
|---|---|
| `1c60701` | P3 bypass: handoff set `EXTRA_SCENE_SOURCE` on every launch, forcing SceneSource always. Now explicit-only; pristine Starter → direct ScreenSource; exception fallback keys off the policy-selected source. |
| `1c60701` | OAuth `ApiException` 10 named as build-registration mismatch on both sign-in paths; 12501/12500 split out (no-PC discriminator). |
| `9e03434` | `liveBroadcasts.insert` missing required `status.selfDeclaredMadeForKids` → API 400 on every create (reuse path unaffected). Always `false` (keeps live chat enabled). |

Ruled out by inspection (all sound): OAuth scopes (`youtube` full scope requested), DirectQuota (day-bucketed, self-heals; pre-P4 leaks cannot wedge it), list/bind/transition request shapes, reuse guards, `LIVE` transition trigger (fires on first confirmation), ingestion parsers, encoder/audio/validator parity with the fork point (validator byte-identical). Fork diff: this clone's history is truncated, so the fork-point (`2812eaad`) file diff substitutes for per-commit blame.

Harness at `9e03434`: 1477 passed, 0 failed.

### 4b. Crash hunt on the fixed build (device report: GO LIVE crashes on all three destinations)

Ground-truth correction: the ~18 MB CI artifact is the *zipped*
APK; it extracts to the ~55 MB APK on the device. The tester IS on
the fixed build — the crash is real on fixed code, not a stale
install. (An earlier reply disputed provenance; that diagnosis was
wrong and is withdrawn.)

| Commit | Fix |
|---|---|
| `ac55136` | Handoff scene-encoding wrapped in try/catch: a scenes-config encode failure can no longer crash GO LIVE; falls back to null (direct ScreenSource). |
| `663a18a` | No-PC crash reporter: global handler persists a REDACTED report (exception class/message, top app frames, last-30 breadcrumbs; rtmp URLs / bearer tokens / key assignments stripped), shown on next launch with COPY REPORT / CLOSE. Breadcrumb call sites mark every go-live stage (tap → gate → provisioning → consent → handoff → service start/stop). |

Main-thread GO LIVE path re-audited at `ac55136` and sound:
handoff assembly, ordered-outputs fan-out, vault/slot reads,
`buildVideoSource`/`swapVideoSource`, `stopBroadcast`, receiver
mapping, projection release, three `as?` casts (all nullable-safe),
`!!` (one, provably non-null), `check/require` (none on the path).
Only scene encoding was unguarded — fixed above.

Harness at `663a18a`: 1490 passed, 0 failed. CI green on
`663a18a` (Development `45247949083`, Android/APK
`45247959942`). Next step needs the device: install the `663a18a`
APK, reproduce the GO LIVE crash, relaunch, COPY REPORT, and send
the report text — it names the crashing frame.

### 4c. Versioned publish (maintainer-authorized 2026-11-23)

The standing no-tags/no-releases rule was explicitly overridden
for this publish. `4a45134` adds a `publish_release` manual-dispatch
flag (default off; push/PR behavior unchanged). Dispatched run
`45250960760`: release-build + publish + emulator install/launch
all green. Published pre-release `v0.5.25-release.588`
(`releases/tag/v0.5.25-release.588`): `MobileGamingStreamer-0.5.25-release.apk`
(57,967,378 bytes ≈ the 55 MB on-device size) + support bundle zip.
Release variant, versionCode 32, pinned-key signed — installs as an
update over prior 0.5.2x builds from this lineage.
This is the build to reproduce the GO LIVE crash on and COPY REPORT from.

## 5. Fix status table (Fixed-tested / Fixed-needs-device / Unresolved)

| ID | Item | Status | Evidence |
|---|---|---|---|
| P1 | STOP-before-service / racing STOP veto | Fixed-tested | Pins + harness; device STOP behavior still needs one-tap confirm |
| P2 | State-machine / stuck-transition guards | Fixed-tested | Pins + harness |
| P3 | SceneSource bypass (explicit-only) | Fixed-tested | `1c60701` pins + harness; needs device GO LIVE to confirm end-to-end |
| P4 | Direct quota / analyzer seam | Fixed-tested | Pins + harness |
| P5-stats | Stats/quality plumbing | Fixed-tested | Pins + harness |
| P5-chat | Chat on secondary outputs | Unresolved | ChatBus gap OPEN (engine seam laid, session window `fd012f5`, no live verification) |
| OAuth-10 | `ApiException` 10 named (build-registration mismatch) | Fixed-tested | `1c60701`, no-PC discriminator |
| YT-create | `selfDeclaredMadeForKids` 400 on create | Fixed-needs-device | `9e03434` + pin; device create/reuse not yet re-run |
| GO LIVE crash | Crash on all three destinations (fixed build) | Unresolved | Crash reporter `663a18a` built to capture it; needs device report text |
| 11 caps | Eleven preserved capabilities | Fixed-tested | Pins + harness (no feature deleted) |

## 6. Next work (Batch 2e, in recon — not started)

Destination management + multi-select GO LIVE UI: the store,
vault slots, union assembly, and gates from 2a–2d are all laid,
but there is no UI to create custom destinations, key them, or
select 3+ outputs — so Part E is engine-complete but
user-inaccessible. Design settled during recon: the legacy
destination radio stays untouched as the session *base*
(NONE / YouTube / manual / dual — wording and behavior pinned),
and a new "extra destinations" section adds managed customs whose
checkboxes union onto the base. Every output combination is
expressible; the GO LIVE button gate stays legacy; a union
`blockReason` backstop plus handoff resolve-verification close the
N4 silent-degrade paths for extras.
