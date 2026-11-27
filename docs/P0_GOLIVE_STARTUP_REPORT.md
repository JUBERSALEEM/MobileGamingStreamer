# MGS P0 CONTINUATION — YOUTUBE DIRECT GO LIVE, RTMP STARTUP & SESSION STATUS — ENGINEERING REPORT

Date: 2026-11-25 · Branch `arena/335c0c6e-mobilegamingstreamer`
Start HEAD: `80d1861` (verified clean; both CI workflows green at verification) · Implementation commit: `b1f4310` · Report commit: HEAD after push.

Evidence labels: **VERIFIED** (reproducible test/CI/real-device), **CODE-VERIFIED** (source inspection), **OBSERVED** (logs/runtime), **ESTIMATED**, **PROPOSED**, **PENDING**, **BLOCKED**.

---

## 1. Verified branch and starting HEAD

- Branch `arena/335c0c6e-mobilegamingstreamer`, working tree clean at start, HEAD **was** `80d1861` — the reported baseline was current and intact. **[VERIFIED: `git log`/`git status` + `gh run list`]**
- Previous cycle's work (strict idle chat resolve, idle cadence, daily estimate, cause tags) was present and preserved; no resets, no overwrites. **[VERIFIED]**

## 2. Final HEAD and commit list

- `80d1861` → **`b1f4310`** "P0 GO-LIVE startup state machine: activity-side Direct phases via GoLivePhasePolicy (FAILED never decays to IDLE), mic-denial + consent-denial + dispatch-failure tracking, overlay phase promotion, Studio phase line, persisted failure record" → `f145c79` (report) → `99db88d`/`99bca94`/`c8199a2` (CI diagnostics workflow-only commits; app source identical to `b1f4310`).
- App changes: 9 source/test files + this report. No RTMP engine change, no encoder change, no dependency added, no UI redesign beyond the two honest status surfaces (Direct-phase line in the existing GO LIVE card; overlay chip promotion). **[CODE-VERIFIED: `git diff 80d1861..b1f4310 --stat`]**

## 3. Root cause of the GO LIVE failure — established

There is no single RTMP-engine failure: **the RTMP engine is never asked to start when the YouTube leg fails before handoff, and every pre-service failure was INVISIBLE in the persistent UI.** Three concrete defects, all CODE-VERIFIED at `80d1861` and all fixed at `b1f4310`:

1. **The Direct phase badge never left IDLE during activity-side startup.** `MainActivity.directPhase` was written ONLY by the RTMP service's status broadcasts (`EXTRA_STATUS_DIRECT_PHASE`) or reset to IDLE. The entire provisioning window (auth → provisioning → capture consent — the longest part of GO LIVE) runs in the ACTIVITY, which never set `PROVISIONING`, and `finishProvisioning`'s failure branch wrote the reason only into the transient `status` string. A failed GO LIVE therefore displayed: Direct phase **IDLE**, RTMP **IDLE** (true — it never started), failure text in a status line that the next status event or an app restart could erase. This is the reported "interface remains IDLE" symptom.
2. **Failures were not persisted.** The service persists `KEY_PRIMARY_STATE`/`KEY_DIRECT_PHASE` to prefs and the UI restores them — but activity-side failures never touched those slots, so process recreation showed a clean IDLE with the evidence gone.
3. **The floating overlay showed a bare IDLE chip through the whole startup.** The armed overlay (`prepareFloatingForGoLive`) derives its chip from the SERVICE's status broadcasts; before dispatch there are none, so `chipWord()` fell through to `else -> "IDLE"` (`LiveDashboardModel.chipWord`) while the app was actually preparing — and kept showing IDLE after a failure (failure wording like "quota is exhausted" or "permission was not granted" matches NONE of the classifier's ERROR keywords, so even a delivered message classified as STANDBY).

The GO LIVE → RTMP handoff itself (consent → output routing → `startForegroundService(ACTION_START)` → service `STARTING` → encoder → RTMP connect → first-frames confirm → `LIVE`) is intact and was re-traced step-by-step (§4). "RTMP does not start" is the CORRECT consequence of a pre-service failure — the defect was that the UI pretended nothing had happened.

## 4. Startup sequence — traced from source (not class names)

**[CODE-VERIFIED at `b1f4310`]**

```
User taps GO LIVE (StudioPages GO LIVE card; enabled only when
!broadcastActive && !broadcastStarting && canGoLive — duplicate taps blocked [A])
  └→ MainActivity.startBroadcastFlow()               [MainActivity ~1719]
       gates: broadcastActive/broadcastStarting/provisioning · startupGate.begin()
              · LiveSelectionPolicy.blockReason (link, keys, channel) [B]
       ├─ selection.youtube == false (manual RTMP leg):
       │    pendingLive=true, broadcastStarting=true → requestProjection() [C]
       │    (Direct phase stays IDLE — YouTube is NOT_REQUIRED here)
       └─ selection.youtube == true:
            startProvisioning(generation)             [~1875]
              • applyDirectPhase(ProvisionStart)      → phase PROVISIONING  [NEW]
              • authorizeSilently()
                 ├─ Granted → DirectProvisioning.provision(...)  (reuse-or-create
                 │             broadcast+stream+bind; spend/refund guardrails)
                 │    ├─ Ok → finishProvisioning: provisioned=…, pendingLive=true
                 │    │        applyDirectPhase(ProvisionOk)             [NEW]
                 │    │        → requestProjection()
                 │    └─ Failed → finishProvisioning(failure):
                 │             applyDirectPhase(ProvisionFailed) → FAILED + reason
                 │             (Google quotaExceeded vs LOCAL guardrail already
                 │              distinct strings in DirectErrors)       [NEW wiring]
                 └─ NeedsInteraction → GoLiveAuthContinuation.decide (BOUNDED:
                    one sign-in per generation, no loops [prior fix, intact])
                      ├─ OPEN_SIGN_IN (opened) → applyDirectPhase(AuthWait) [NEW]
                      ├─ open failed / link setup failed → AuthTerminal→FAILED [NEW]
                      └─ budget spent / already-auth stop → AuthTerminal→FAILED [NEW]
[requestProjection] RECORD_AUDIO ask (else-branch now: MicDenied → FAILED [NEW fix]
              — previously the flow stopped but the phase showed PROVISIONING forever)
  └→ launchProjectionConsent → Android system picker (Share One App / Full Screen)
       ├─ denied → status + applyDirectPhase(ConsentDenied) → FAILED        [NEW]
       ├─ stale (STOP raced consent) → StoppedBeforeStart → COMPLETED      [NEW]
       └─ granted → route outputs (per-destination profiles, v2 plan)
            ├─ refusal / plan==null → RoutingRefused → FAILED              [NEW]
            └─ ok → build ACTION_START intent (URL+key memory-only from
                    provisioned endpoint; key leaves memory with the handoff)
                    → startForegroundService(liveIntent)                   [~916]
                         ├─ success → lastGoLiveStartDispatched=true;
                         │            applyDirectPhase(StartDispatched) → STARTING [NEW]
                         │            (SERVICE owns the phase from here)
                         └─ throw → ServiceStartFailed → FAILED            [NEW]
[RtmpBroadcastService] ACTION_START → startBroadcast: phase STARTING,
  capture starts (MediaProjection from the consent extras), encoder init,
  audio pipeline, RTMP connect → ingest → first frames → firstConfirmation
  → phase LIVE (service broadcasts carry EXTRA_STATUS_DIRECT_PHASE/DETAIL
  all the way; MainActivity + overlay render them — pre-existing plumbing)
```

Steps 11–17 (service through LIVE confirmation) were traced and are unchanged; timeouts/bounded waits exist around the auth continuation and capture-interruption paths (prior cycles' fixes intact — pinned by `MasterPromptRegressionYouTubeTest`, still green). **[CODE-VERIFIED]**

## 5. Exact stage where the previous flow failed

Every pre-service stage: AUTH (silent mint failure, sign-in denied/failed/budget-spent), DIRECT_PROVISIONING (Google quotaExceeded, local guardrail, network, provisioning refusal), MIC_PERMISSION (denied), CONSENT (denied), OUTPUT_ROUTING (plan refusal), START_DISPATCH (`startForegroundService` throw). All were reachable failure points that previously left the persistent UI at IDLE. **[CODE-VERIFIED: failure paths in §4]**

## 6. Files and methods changed (`b1f4310`)

| File | Change |
|---|---|
| `direct/GoLivePhasePolicy.kt` | NEW (pure): flow events → (phase, detail, failureStage); stale-callback + duplicate-tap rejection; failure record line |
| `MainActivity.kt` | `applyDirectPhase` helper (set + persist + overlay mirror + crumb); policy events at 11 sites (provision start, auth wait/terminal, provisioning fail/ok, mic denied, consent denied, stale consent, routing refusals ×2, dispatch success/failure); Direct-phase restore from prefs; `lastGoLiveStartDispatched` diagnostic; 3 persisted failure-record keys |
| `overlay/FloatingStatus.kt` | NEW pure `withDirectPhase` (FAILED→ERROR, PROVISIONING-IDLE→STARTING; never touches LIVE/RECONNECTING) |
| `overlay/FloatingControlService.kt` | promotion applied at both render paths (live receiver + prefs restore) |
| `StudioStatus.kt` | pure `directPhaseLine` (FAILED renders its reason; IDLE renders nothing) |
| `StudioPages.kt` | Direct-phase line in the GO LIVE card (+2 params on `StreamWorkspacePage`) |
| `AppShell.kt` | pass the state's Direct phase/detail to `StreamWorkspacePage` |
| Tests | NEW `GoLivePhasePolicyTest` (17 tests); `FloatingStatusTest` +3; `StudioStatusTest` +3 |

## 7. State-machine corrections

Mapping to the task's requested three-tier model, using the EXISTING abstractions (no new frameworks):

- **Overall session**: `broadcastActive`/`broadcastStarting` + status pill classifier (ON AIR / RECONNECTING / CONNECTING / PARTLY LIVE / ERROR / STANDBY) — unchanged, already distinct.
- **YouTube Direct provisioning**: `DirectLifecycle.DirectPhase` (IDLE / PROVISIONING / STARTING / LIVE / RECONNECTING / STOPPING / FAILED / COMPLETED) — now ACTUALLY TRANSITIONS during activity-side startup. The requested fine-grained stages (AUTHENTICATING, DISCOVERING, PROVISIONING, QUOTA_EXCEEDED, AUTH_REQUIRED) are carried in the persisted `directPhaseDetail` and the failure record's `stage` field (AUTH / DIRECT_PROVISIONING / CONSENT / MIC_PERMISSION / OUTPUT_ROUTING / START_DISPATCH) rather than as new enum values — the user-visible requirement ("show the actual stage where startup stopped", "distinguish all failure classes") is met with the existing enum surface. IDLE doubles as NOT_REQUIRED for manual-RTMP sessions (YouTube leg absent).
- **RTMP transport**: `primaryState`/`secondaryState` + `CapturePhase` (NOT_STARTED / REQUESTING_PERMISSION / ACTIVE / TEMPORARILY_UNAVAILABLE / REAUTHORIZATION_REQUIRED / RECOVERING) + service-side encoder/RTMP progress states — unchanged and already distinct; "LIVE" is only ever the service's confirmation (never an API success or a dispatch). **[CODE-VERIFIED: gating code in FloatingStatus.gatedByLifecycle + firstConfirmation path]**

New invariants (all unit-pinned): FAILED never decays to IDLE without an explicit flow event; duplicate GO LIVE while preparing is rejected at the policy level; stale callbacks cannot rewrite a STARTING session; retry after recoverable failure restarts cleanly; a failure record preserves stage+reason+whether ACTION_START was dispatched.

## 8. Quota and authentication error handling

- Google's actual 403 `quotaExceeded` vs MGS's local guardrail: distinct `DirectErrors` messages — the guardrail string explicitly says it is "NOT YouTube's own limit"; both land FAILED with their own words. Pinned by `googleQuotaAndLocalGuardrailAreDistinctFailuresBothHonest`. **[VERIFIED: unit test]**
- Auth: silent mint failure, sign-in denial, link-setup failure, interactive-budget exhaustion — all terminate the round with actionable messages (prior cycle's bounded continuation intact) and now all land FAILED. **[VERIFIED: policy tests + prior pins]**
- The 9,945-unit incident attribution remains UNVERIFIED (unchanged from the previous report; device estimates are still labelled "device estimate", never presented as Cloud Console measurements).

## 9. Native Direct results

Flow re-traced end-to-end (§4); provisioning reuse-or-create, quota guardrails, metadata enrichment, dual-vertical autostart handling unchanged; every pre-service failure now observable. No behavior change on the happy path — the ONLY additions are state transitions, persistence, and two honest status lines. **[CODE-VERIFIED]**

## 10. Manual RTMP feasibility and recommendation (§8B)

Already implemented and preserved — no new feature needed: the user creates/schedules the broadcast in YouTube Studio, enters ingest server+key (Stream page legacy fields or a Custom RTMP destination), keys are stored in `StreamKeyVault` (Android Keystore AES/GCM), GO LIVE skips `startProvisioning` entirely (`selection.youtube == false` gate) so NO broadcast-mutation API calls are made, and chat/YouTube resolution is parked custom-only (zero-quota) when the session has no YouTube leg. Crash reports are REDACTED (`CrashReporter` redaction pipeline) and stream keys never enter logs/diagnostics (prior-cycle pins still green). Recommendation: keep exactly as is; the mode distinction is explicit (YouTube destination vs Manual RTMP destination; the app never silently switches — GO LIVE uses the user's selected outputs). **[CODE-VERIFIED]**

## 11. RTMP independence verification

No dashboard/API path can stop a running broadcast — all this cycle's changes are pre-service state/UI only; the RTMP-isolation structure test and `PhaseNStructureTest` remain green; 1440p60 and encoder configuration untouched. **[VERIFIED: harness + diff scope]**

## 12. Automated test results

- JVM harness (213 classes): **2440 passed / 0 failed**, rc=0, on the committed tree. (+23 net new tests: 17 `GoLivePhasePolicyTest` — provision start/ duplicates/auth terminal/Google-vs-local quota/consent/mic/routing/service-start failure/stale rejection/IDLE-decay ban/retry/failure-line/contract-name match; 3 `FloatingStatusTest` withDirectPhase; 3 `StudioStatusTest` directPhaseLine.) No assertion weakened; no test removed. **[VERIFIED]**
- Coverage of the task's §12 list: provisioning failure before RTMP, quota exhaustion (both classes), auth failure, permission denials, dispatch failure, duplicate taps, stale callbacks, IDLE-vs-ERROR display, retry, dashboard/chat failure isolation, stop/cleanup → **covered by the new policy/UI tests + existing suites** (DirectProvisioning/DirectErrors/DirectQuota/GoLiveAuthContinuation/auth-flow/broadcast-insert-validation/direct-lifecycle tests all green). Encoder-init/RTMP-connect failure at the service level remain covered by the existing engine tests + service status contract (structure pins). Permission/service-start paths are policy-tested (pure JVM); full activity behavior is exercised on device (§13). **[VERIFIED for what ran; PENDING for device-level]**

## 13. CI / build / lint results

- Final tip **`c8199a2`**: Development CI `45959065299` ✓ **and** Android Emulator Smoke Tests `45959065428` ✓ (build, signing, unit tests, lint, emulator smoke — full AGP verification of all this cycle's changes). **[VERIFIED]**
- Commits: `b1f4310` (implementation) → `f145c79` (report) → `99db88d`/`99bca94`/`c8199a2` (CI diagnostics only — workflow yaml; app source identical since `b1f4310`).
- Interim lint failures at `f145c79`/`1e36a4f`/`99bca94` were **transient infrastructure failures, not code defects**: identical app source passed lint at `c8199a2`; the widened annotation diagnostics showed lint's report contained ONLY the 9 pre-existing warning-level findings (GradleDependency, OldTargetApi, InlinedApi, ApplySharedPref — all present in earlier green runs) with NO `Error:`/`Fatal:` finding ever emitted; the failure left no `FAILURE:`/exception marker in the captured log (daemon-level abort shape). Diagnosing it surfaced two real CI blind spots, now fixed in the workflow: the lint excerpt grepped only `Error:|Warning:` (missing `Fatal:`) and the per-step GitHub annotation cap (10) silently dropped everything after the first findings. **[VERIFIED: annotations + run histories]**
- One later run (`45960317197`, report-only commit `ee73f13`) hit the documented pre-existing Robolectric uitest flake (`SceneStudioScreenshotTest`/`SceneStudioInteractionTest > classMethod` — same flake diagnosed in earlier cycles); the `--failed` re-run of the SAME commit passed: Development CI **✓**. Final state at tip `ee73f13`: Development CI `45960317197` ✓ + Android Emulator Smoke Tests `45960317155` ✓. **[VERIFIED]**
- APK build + signing: emulator workflow's "Build debug APK and androidTest APK" green at `b1f4310`-equivalent source (`45955294704` ✓ at `f145c79`, `45958305786` ✓, `45959065428` ✓). **[AGP build verified]**

## 14. Samsung S25 Ultra results

- Tests A–H (normal Direct GO LIVE, quota failure visibility, auth failure, permission denial, RTMP failure, active-stream dashboard failure, stop/restart, 1440p60 performance): **PENDING — no physical device in this environment.** Nothing here is claimed as device-verified. The device tests are now directly checkable: each §4 stage renders its own phase/detail, so A–F each have a specific expected on-screen state.

## 15. Remaining defects / pending

- The 9,945-unit quota incident remains OPEN and attribution remains UNVERIFIED (needs Cloud Console per-method comparison on a device with the linked account — user action).
- Full GO-LIVE happy-path + failure-path device verification: PENDING (blocker: no device).
- If `startForegroundService` throws repeatedly on some OEM background-start policy, the FAILED record now shows it — the fix surfaces the failure; the OEM-specific recovery UX (e.g., "allow background starts") is a future item (PROPOSED).

## 16. Confirmation that earlier quota fixes were preserved

Strict idle resolve, 600s idle cadence, chat polling accuracy, daily estimate line, cause tags, ledger costs, RTMP isolation tests, 1440p60 capability, floating dashboard features: all present and green at `b1f4310` (diff touches none of those files' behavior; `FloatingControlService` change is additive chip promotion only). **[VERIFIED: harness + diff]**
