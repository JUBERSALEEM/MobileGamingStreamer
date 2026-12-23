# Phase 04 — Floating chat and overlay optimization

Date: 2026-12-15 (UTC)
Branch: `arena/5d8f3871-mobilegamingstreamer`
Starting HEAD (verified against live remote): `5cdb9c48bd8da32185b57cfa12e6b47af149d038` (Phase 03A commit)
Phase 03 report: `docs/PHASE03_RTMP_DIAGNOSTICS_PROVIDER_IDENTITY.md`
Phase 03A report: `docs/PHASE03A_VIDEO_PIPELINE_INTEGRITY.md`
Phase 02 qualification evidence preserved: run `#921` `verify_only` PASS, run `#922` `release_verification_only` PASS, qualified SHA `7bc0b164c91612b44448b6bbde8365768615f1bc`.

> Scope boundary: Phase 04 only. No Phase 05 work, no Smart Auto ladder changes, no blanket quality cap, no direct GPU texture-to-encoder replacement, no Bitmap/ImageReader CPU frame copies, no RTMP TLS/security weakening, no release signing/versioning/Play publication changes. Preserves Phases 01/02/03/03A and the original 11-phase roadmap. **Global CI freeze observed**: no workflow dispatch, reruns, indirect CI triggers, APK/release/emulator workflows, and no workflow disabling. Phase 03A physical-device and receiver-side validation remains **DEVICE PENDING** and is not closed here. JVM/local harness results are never presented as Android/device verification.

## Audit basis (read before coding)

- `docs/ROADMAP.md`, `docs/MASTER_PHASE_EXECUTION_STATUS.md`, `docs/PHASE03_RTMP_DIAGNOSTICS_PROVIDER_IDENTITY.md`, `docs/PHASE03A_VIDEO_PIPELINE_INTEGRITY.md`.
- Full floating overlay production path: `overlay/` (4,916 Kotlin lines) — `FloatingControlService.kt`, `OverlayChatController.kt`, `OverlayChatCardsController.kt`, `OverlayChatRows.kt`, `LiveDashboardView.kt`, `LiveDashboardModel.kt`, `LiveDashboardMetrics.kt`, `ArcDestinationListView.kt`, `FloatingMetrics.kt`, `FloatingStatus.kt`, `OverlayPosition.kt`, `OverlayRefreshPolicy.kt`, `OverlayWindowOwner.kt`, `CompactPillFit.kt`, `FloatingPillLayout.kt`, `FloatingCardRules.kt`, `ArcOverlayStyle.kt`, `OverlayTheme.kt`, `FloatingAudioPanel.kt`.
- Full chat production path: `chat/` (7,308 Kotlin lines) — `ChatBus.kt`, `ChatSessionManager.kt`, `ChatAndroidWiring.kt`, `YouTubeChatProvider.kt`, `YouTubeChatTransportCoordinator.kt`, `GrpcYouTubeChatStream.kt`, `YouTubeChatApi.kt`, `TwitchChatProvider.kt`, `TwitchChatApi.kt`, `ChatQuotaLedger.kt`, `ChatMessageDeduplicator.kt`, `ChatRecoveryPolicy.kt`, `ChatBackoff.kt`, `ChatRateLimiter.kt`, `ChatSessionQuotaGuard.kt`, `ChatCardPolicy.kt`; plus `studio/chat/ChatStatusPanel.kt` and `scene/WidgetMetricsBus.kt`.
- Destination status, metrics and identity: `capture/OutputStatusCodec.kt`, `capture/FpsStatusSnapshot.kt`, `capture/RtmpBroadcastService.kt`, `ProviderMarks.kt`, `destinations/RtmpProviderIdentity.kt`, `app/src/main/res/drawable/ic_provider_*.xml`, and `overlay/ArcDestinationListView.kt`.

## Gap matrix (evidence-based status after Phase 04)

| Area | Status | Evidence / remaining gap |
|---|---|---|
| Compact translucent glass HUD, essential live status and metrics | **COMPLETE (code) / DEVICE PENDING (visual)** | `LiveDashboardView.kt` renders one 8-child compact row (app icon, status chip + ASI, WATCHING, LIKES, VIEWS, MSGS, TIME, EXPAND); per-view text guards prevent redundant invalidation; `CompactPillFit.widthPx` and `resizeCompactToContent()` fit content within screen width with 12dp side margin; no continuous blur shader. Actual gameplay/HUD obstruction on BGMI requires device visual check. |
| Predictable dragging, clamping, rotation/display-size/service-recreation position | **COMPLETE (code) / DEVICE PENDING (device)** | Main pill uses `OverlayPosition.restore`/`clamp` + `attachWindowDrag` anchored on `getLocationOnScreen`; `displayRefresh` re-clamps dashboard, panel and now chat cards on `ComponentCallbacks.onConfigurationChanged`/AppOps changes. Card drag clamp and restore were defective and are fixed (below). |
| Reliable expand/collapse/dismiss without stopping broadcast | **COMPLETE (code) / DEVICE PENDING (device)** | `showBubble()`/`showCompact()`/`showPanel()` only change visibility and ticker ownership; `dismissBubbleByDrag()` removes overlay views without issuing a broadcast stop while active; `removeOverlayViews()`/`onDestroy()` detach every window and cancel all callbacks. |
| Accessibility descriptions and touch targets | **COMPLETE (code) / DEVICE PENDING (device)** | Metric captions carry `contentDescription`, status chip has descriptive text, card tap opens Stream Controls, send button has `contentDescription`; panel provider rows are 40dp, send row 48dp, destination rows ≥ 48dp. TalkBack/Galaxy S25 Ultra verification pending. |
| View recreation / allocations / main-thread blocking in overlay | **PARTIAL → IMPROVED / DEVICE PENDING (profiling)** | `LiveDashboardView.render` guards each text/color assignment, `renderAsi()` skips identical values, `OverlayChatController.renderMessages` uses `OverlayChatRows.shift` incremental mounting; chat cards previously rebuilt all views on every visible change and now reuse views by key and mutate the existing `GradientDrawable`. Allocation/frame-time profiling still requires a device. |
| Chat delivery architecture (gRPC primary, REST fallback, quota/reservations, six-hour target) | **COMPLETE (local contract tests) / DEVICE PENDING (live quota)** | `YouTubeChatProvider` gRPC `StreamList` primary with REST `liveChatMessages.list` fallback, `ChatQuotaLedger`, `ChatSessionQuotaGuard`, `ChatMessageDeduplicator` (2,048 replay keys), `ChatRateLimiter`, `ChatRecoveryPolicy`, generation-fenced single-owner workers preserved unchanged. 6-hour simulation suite passes (`113 passed` base chat-contract suite). Live six-hour quota proof remains device/live-account pending. |
| Compose recompositions / repeated emissions / duplicate counting | **COMPLETE (code) / DEVICE PENDING (profiling)** | Demonstrated defects in `ChatBus` and `ChatSessionManager` fixed (below). `ChatStatusPanel`'s 1.5s poll now short-circuits on unchanged `ChatBus.current` identity; no extra polling loop added. |
| Unbounded queues / stale messages after session change | **COMPLETE (code) / DEVICE PENDING (device)** | Per-provider ring 100 × providers, `ChatCardPolicy` 3 visible / 8 queued / 8s lifetime, panel 30 rows; session stop now clears `ChatBus.clearMessages()` and overlay chat controllers reset their cursors/cards. |
| Displayed metrics traceability (viewers, likes, views, chat count, elapsed time, bitrate, FPS) | **COMPLETE (code) / DEVICE PENDING (receiver)** | Every value comes from `RtmpBroadcastService` status extras or `ChatBus`: viewers/likes/views from YouTube stats polls gated by `broadcastActive && >= 0`; chat count from `ChatBus.receivedCounts` (reset at session start) via `FloatingMetrics.sessionMessages`; elapsed time from YouTube-confirmed `liveStartMs` gated by `liveSinceFor`; bitrate from `EXTRA_STATUS_MEASURED_BITRATE`; FPS from `FpsStatusSnapshot`/status owner fence. Unavailable/inactive → `—`; nothing fabricated or defaulted to zero. |
| Per-destination multistream status and failure isolation | **COMPLETE (code) / DEVICE PENDING (receiver)** | `OutputStatusCodec` (`os1\t`, 10 rows, 64k encoded / 96 label / 4043 detail / 8192 display-line caps) sanitizes and decodes whole payload; `ArcDestinationListView` renders decoded rows with no inferred state; `DestinationDeliveryIsolation` and `VideoBacklogPolicy` isolate destinations; one failed destination does not mark others failed. |
| Provider identity and distinct icons | **COMPLETE (code)** | `RtmpProviderIdentity` derives identity from parsed DNS-normalized host only (YouTube Direct provisioning exception); never from editable names or arbitrary preset IDs. Seven distinct `ic_provider_*.xml` brand paths (YouTube, Twitch, Facebook, TikTok, Instagram, Kick, generic RTMP) verified 1:1 against `ProviderMarkAssets` and rendered through `ArcDestinationListView`. |
| Overlay lifecycle/concurrency stress scenarios | **PARTIAL (code + JVM contracts) / DEVICE PENDING (runtime)** | Ticker ownership, session fencing, owner-change resets, display-change reclamp and stale-stats clearing verified in code and structural regression tests. Actual rapid expand/collapse/dismiss, rotation, network loss/reconnect and old-session event drills require the physical device. |
| Android production/instrumentation compilation, lint, emulator, device | **BLOCKED / NOT VERIFIED** | No Android SDK/Gradle locally; global CI freeze forbids CI, APK, lint and emulator workflows. |

## Demonstrated defects and fixes

### 1. ChatBus allocated a new immutable snapshot on redundant and duplicate updates
**Evidence.** `ChatBus.postMessage` ran `none { ... }` + `filterNot { ... }` (two full-ring scans/copies) even when a poll overlap re-delivered an existing provider-scoped id, and then published a new `Snapshot` — invalidating the `snap === lastSnapshot` identity fast path in `OverlayChatController.refresh()` and `OverlayChatCardsController.refresh()`, and causing `ChatStatusPanel`'s `mutableStateOf` to recompose on every duplicate. `postState`/`postNote` also allocated a new `Snapshot` on every repeated `LIVE` page or identical quota/poll note.

**Fix.** `ChatBus.postMessage(message): Boolean` returns `true` only for a genuinely new provider-scoped id; duplicates with identical content return `false` without touching `snapshot`, while same-id changed content still moves to the tail (original order contract). New messages use one `indexOfFirst` + single append/drop at the ring cap. `postState` and `postNote` return without allocating when the value is unchanged. `ChatSessionManager.host.postMessage` now increments its atomic `sessionCounts` only when `ChatBus.postMessage` reports a new delivery, so the session chat counter cannot be inflated by poll overlap.

**Regression tests.** `ChatReceivedCounterTest.duplicateAndRepeatedStateOrNotePostsPreserveSnapshotIdentity`, `sameIdWithChangedContentMovesToTheTailWithoutRecounting`, `clearingMessagesAtSessionEndKeepsProviderStatesAndNotes`; `ChatSessionManagerTest.sessionMessageCountsIgnoreDuplicatePollDeliveries`.

### 2. Layer-2 chat cards could stay frozen on screen, rebuild all views, and be dragged mostly offscreen
**Evidence.** `OverlayChatCardsController.stop()` stopped the tick loop but never hid its `WindowManager` window, so the last cards remained over gameplay after hiding/collapsing. Its tick returned when `service.isUserHidden()` while leaving `ticking = true` with no pending callback; any future `start()` would return early forever. `refresh()` called `box.removeAllViews()` and re-inflated all card views on every visible change. Drag and restore used a hardcoded `dp(120)` clamp for a `280dp`-wide window, allowing most of the window offscreen, and did not re-clamp on rotation/display-size changes (`displayRefresh` only handled dashboard + panel). Theme changes repainted only new arrivals.

**Fix.**
- Added `OverlayRefreshPolicy.cardsVisible(ticking, attached, userHidden)` and used it in `refresh()`.
- `stop()` hides the container, clears `renderedKeys`, and sets `ticking = false`; the tick calls `stop()` if `isUserHidden()` turns true, so a later `start()` can re-arm.
- `start()` baselines `lastSeenSnapshot`/`lastSeenKey` on the current bus so hidden-period history never bursts onto the screen.
- `resetForNewSession()` clears cards, cursor and children; `fitToDisplay()` re-clamps the window and persists the clamped coordinates, called from `FloatingControlService.displayRefresh`.
- Restored position and drag now use `OverlayPosition.restore` / `clampDraggedTo` with the real measured window width/height and `getLocationOnScreen` drag anchoring.
- Card views are reused by `card.key` with in-place `paintCard()` text/color updates and reuse of the existing `GradientDrawable`; theme changes force a repaint of existing cards.

**Regression tests.** `OverlayRefreshPolicyTest.cardsVisibleRequiresRunningTickerAndVisibleOverlay`; `OverlayChatEfficiencyTest.chatCardsWindowUsesSharedClampAndRestoresSavedPosition`, `chatCardsTickerAndVisibilityStayCoupled`, `overlayServiceRefreshesAllWindowsOnDisplayChangeAndClearsSessionChat`.

### 3. Panel chat ticker could permanently stop after a transient hidden state; old-session chat could linger
**Evidence.** `OverlayChatController.tick` returned on `!service.isPanelVisible()` while leaving `ticking = true` and no callback scheduled. `start()` did not baseline `ChatBus.current`, so reopening could replay accumulated history; `stop()` cleared `rows` that are not used by the controller's `renderedKeys`/`messageBox` state.

**Fix.** Tick reschedules while `ticking` when panel is transiently invisible; `start()` baselines `lastSnapshot = ChatBus.current`; `stop()` cancels the callback and clears `lastSnapshot` without discarding mounted views; `resetForNewSession()` clears mounted rows and cursors on session end/owner change. `RtmpBroadcastService` session stop now calls `ChatBus.clearMessages()` (message ring + counts only; provider states, notes, outbox preserved) and `FloatingControlService` resets overlay chat controllers on session end and accepted status-owner change.

**Regression tests.** `OverlayChatEfficiencyTest.panelChatTickerReschedulesAndBaselinesOnStart`, `stopClearsStaleDirectLikesAndSessionChat`.

### 4. Stale Direct likes survived session stop in persisted status
**Evidence.** `RtmpBroadcastService` session stop cleared `directStatsConcurrent`, `directStatsTotal` and `directStatsAtMs`, but left `directStatsLikes` intact; the next status publish could expose the previous stream's like count even though `KEY_STATS_LIKES` is read on service recreation.

**Fix.** Added `directStatsLikes = null` alongside the other stats in the session-stop path. `FloatingMetrics`/`FloatingControlService` already gate likes on `broadcastActive && statsLikes >= 0`, so inactive/stopped states read `—`.

**Regression test.** `OverlayChatEfficiencyTest.stopClearsStaleDirectLikesAndSessionChat`.

### Non-defects verified (no speculative changes)
- **Provider icons/identity:** 7 distinct, correct brand vector paths; endpoint-based identity with the documented YouTube Direct exception; no name/preset-ID inference.
- **Destination status codec:** bounded, sanitized and decoded whole payload; multi-destination failure isolation is already implemented; one failed destination does not mark others failed.
- **Chat worker ownership/quota:** single-owner worker architecture, gRPC `StreamList` primary and REST fallback, quota reservations and 6-hour target are intact (no polling loop added; no quota behavior changed).
- **Compact pill content:** 8 children in the compact row (icon + status + 5 metrics + expand); no oversized blur or continuous animation; text cells are always visible with `—` when unavailable.

## Final review — Overlay chat card view reordering (starting HEAD `27b1ac5`)

**Confirmed defect.** Yes — reproducible. In the Phase 04 initial commit, `OverlayChatCardsController.refresh()` reconciled views with:

```kotlin
if (view.parent !== box || box.getChildAt(index) !== view) {
    box.addView(view, index)
}
```

Android `ViewGroup.addView(child, index)` throws `IllegalStateException("The specified child already has a parent. You must call removeView() on the child's parent first.")` whenever `child.getParent() != null`, **including when the parent is the same `ViewGroup`**. Whenever a reused card needed a different child index (e.g. sliding window `[a,b,c] → [c,a,b]` on rapid arrivals/expiry), the call threw. The surrounding `catch (_: Exception) {}` hid it, but `renderedKeys` had already been assigned to the desired window — so later ticks with matching keys skipped reconciliation entirely, leaving cards incorrectly ordered or missing until a theme change or session reset.

**Root cause.** Reordering an already-attached view by `addView(view, index)` without first detaching it; plus assigning `renderedKeys` before reconciliation succeeded and swallowing the structural exception.

**Fix.** Extracted the reconciliation algorithm into a pure-Kotlin `OverlayChatCardsReconciler` + `CardViewHost<V>` contract that faithfully mirrors Android `ViewGroup` semantics (`indexOfChild == -1` means unattached, `addView` requires unattached child and `0 <= index <= childCount`, violations throw):
1. Map attached children by `Card.key`; remove stale, untagged, and duplicate-key children first (from the end so indices stay valid).
2. For each desired window index, reuse the view by key or inflate a new one, call `bind` (text/theme), and skip structural work when `indexOf(view) == index`. If attached at a different index, `removeViewAt(current)` before `addView(view, index)`; new views are unattached.
3. Assert final invariants with `check(...)`: no unconsumed views, `childCount == window.size`, exact child tag order; duplicate window keys fail loudly.
4. `OverlayChatCardsController` adapts its `LinearLayout` through `CardViewHost<View>` with an explicit `view.parent != null` guard, calls `reconcile` outside any swallowing catch, sets `renderedKeys` only after success, and logs tick exceptions via `Log.e("MGS-ChatCards", ...)`.

View reuse is preserved (no `removeAllViews`/re-inflate), operations are minimal when order is already correct, and final child order exactly matches `ChatCardPolicy.visible(cards)`.

**Regression coverage** (`OverlayChatCardsReconcilerTest.kt`, 10 tests): baseline reproduction asserting the old `addView` branch throws Android's `IllegalStateException`; reorder without view recreation; insertion and expiry; removals and empty windows; duplicate message content updates rebind with zero structural churn; duplicate-tagged/untagged child cleanup; rapid 15-step message sequence with bounded unique attached views; repeated-refresh no-op; loud structural failures; and `ChatCardPolicy.visible` ordering parity. `OverlayChatEfficiencyTest.chatCardsTickerAndVisibilityStayCoupled` pins the controller wiring to the reconciler and asserts the old unsafe branch is gone.

## Exact files changed (Phase 04 production + tests + harness)

Production (8):
1. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatBus.kt`
2. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt`
3. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`
4. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt`
5. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatCardsController.kt`
6. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatController.kt`
7. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayRefreshPolicy.kt`
8. `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatCardsReconciler.kt` (new; final review)

Tests (6):
9. `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatReceivedCounterTest.kt`
10. `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManagerTest.kt`
11. `app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayRefreshPolicyTest.kt`
12. `app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatEfficiencyTest.kt` (new)
13. `app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatCardsReconcilerTest.kt` (new; final review)

Local harness (1):
14. `tools/jvm-harness/run-chat-contracts.py` (added `RtmpEndpointPolicy.kt` to compile closure and optional `MGS_CHAT_EXTRA_PROD`/`MGS_CHAT_EXTRA_TESTS` env vars)

Documentation (2):
15. `docs/PHASE04_FLOATING_CHAT_OVERLAY_OPTIMIZATION.md` (this file)
16. `docs/ROADMAP.md` (Phase 04 section appended; earlier phases untouched)

## Local validation (exact outcomes)

| Check | Result |
|---|---|
| Focused chat/direct/overlay JVM harness (`tools/jvm-harness/run-chat-contracts.py`, 28 test classes: 18 base + 10 Phase 04 focused classes incl. 10 `OverlayChatCardsReconcilerTest` cases, real Kotlin 2.2.20 + JDK 25) | **206 passed, 0 failed** (1 pre-existing deprecation warning) |
| Base chat/direct contract suite only (unset extras) | **113 passed, 0 failed** — gRPC primary + REST fallback, quota/reservations, 6-hour simulations, fencing/cancellation/dedup preserved |
| Kotlin syntax/parse scan over all modified `.kt` files | **PASS** — no syntax errors (Android/Gradle symbols unresolved locally, expected) |
| Phase 03A focused viewport harness (`bash .cache/phase03a/run_focus.sh`) | **34 passed, 0 failed** |
| Phase 03A comprehensive JVM harness (`python3 -B .cache/phase03a/run_comprehensive.py`, 165 main + 143 test sources, 144 test classes) | **1,232 passed, 0 failed** (2 pre-existing warnings) |
| Python unittest sweep (`scripts`, excluding `_FailedTest.test_audio_learning_context`) | **304 OK**, embedded Kotlin harnesses **801 passed, 0 failed** |
| `scripts/test_play_privacy_boundaries.py -v` | **9 OK** |
| RTMP/rootencoder/scene-engine upstream manifests, `scripts/check_duplicate_imports.py` | **PASS** — 69+7, 147+2, 76+2, 48 exact + 17 adaptations; 982 Kotlin files, 0 duplicate imports |
| `git diff --check` | **PASS** |
| Android production/instrumentation compilation | **NOT VERIFIED** — no Android SDK/Gradle locally |
| Android lint | **NOT VERIFIED** — no Android SDK/Gradle locally |
| Emulator / instrumentation tests | **NOT VERIFIED** — no Android SDK/emulator locally |
| CI (any workflow) | **NOT RUN** — strict global CI freeze; no dispatch/rerun/indirect trigger |
| Physical device / receiver proof | **DEVICE PENDING** — including all Phase 03A gates |

`scripts/test_audio_learning_context.py` remains **BLOCKED** in the reconstructed local toolchain by missing JVM `kotlinx-coroutines-core-jvm`; no dependency or production code was added to work around it.

## Chat efficiency and quota safeguards

- No provider polling loop, quota reservation, transport coordinator, rate limiter or session-fencing logic was modified. `YouTubeChatProvider` still drives gRPC `StreamList` primary with REST fallback; `ChatQuotaLedger`, `ChatSessionQuotaGuard`, `ChatMessageDeduplicator`, `ChatRecoveryPolicy` and `ChatRateLimiter` remain intact.
- Redundant `ChatBus` snapshots and duplicate counter increments were removed on the exact delivery path, so Compose and overlay consumers skip work on duplicate/unchanged emissions without changing which messages are delivered or counted.
- 6-hour simulation outcomes are unchanged: `short-lived-streams-6h` `chatSessionUnits=727/900/1000`, `estimatedUnits=799`, `REST=119 (595 estimated units)`, `overlap=0`, `duplicates=0`; `fallback-6h` `chatSessionUnits=727/900/1000`, `estimatedUnits=799`, `REST=118 (590 estimated units)`, `duplicates=1`, `overlap=0` (documented REST pagination overlap, fenced by dedupe).
- Overlays consume `ChatBus.current` on bounded 1s (cards) and 1.5s (panel) main-thread ticks, both stopped when hidden; no new dispatcher/worker/thread was introduced.

## Overlay performance and lifecycle behaviour

- Compact dashboard and panel: one set of `WindowManager` windows owned by `FloatingControlService`, created once via `OverlayWindowOwner`, detached on `removeOverlayViews()`/`onDestroy()`; `ComponentCallbacks` + AppOps listener trigger re-clamp only on actual display/theme change, not per frame.
- Layer-2 cards: one separate window created once, hidden (`View.GONE`) when stopped/dismissed/expired, `ticking=false` on stop, keyed view reuse, bounded 3 visible / 8 queued / 8s lifetime, drag and restore clamped to real display and measured window bounds.
- Panel chat: incremental tail mounting via `OverlayChatRows.shift`, baseline on `start()` to avoid replay bursts, tick rescheduled when `ticking` while transiently hidden, reset on session end/owner change.
- No expensive continuous blur, Bitmap/ImageReader CPU frame copy, or unbounded animation was added.

## Remaining blockers and device acceptance procedures (DEVICE PENDING)

1. **Phase 03A gates remain OPEN** — local screen recording, local RTMP receiver recording (`ffprobe`/`ffmpeg`), YouTube landscape vs portrait receiver comparison, single vs multistream isolation, orientation/resize drill, thermal/latency/AV-sync. See `docs/PHASE03A_VIDEO_PIPELINE_INTEGRITY.md`; Phase 04 does not close any of them.
2. **Overlay gameplay drill** (Galaxy S25 Ultra class, BGMI): start a real stream, verify compact glass HUD legibility and no crosshair/minimap/HUD obstruction; drag bubble, dashboard and chat cards to all edges; rotate portrait↔landscape and resize display; verify every window stays fully onscreen and keeps its position after service recreation; rapidly expand/collapse/dismiss and reopen without stopping the broadcast; check accessibility descriptions/touch targets with TalkBack.
3. **Chat/lifecycle drill**: link YouTube and Twitch, verify gRPC primary + REST fallback under network loss/reconnect, six-hour quota usage against the documented target, duplicate/reordered arrivals, new-session start after stop, old-session events after unlink/re-enable, and no stale messages/cards/likes across sessions.
4. **Multistream/status drill**: configure multiple destinations, fail one destination and confirm others remain LIVE with distinct correct provider icons and honest unavailable/stale states; verify chat count, viewers, likes, views, elapsed time, bitrate and FPS against provider/receiver truth.
5. **Android build/lint/emulator + final consolidated CI**: deferred until all planned phases are complete and the user explicitly authorizes final qualification under the global CI freeze.
6. **Card-reordering runtime limitation**: the fix and its regression tests reproduce Android `ViewGroup.addView(child, index)` parent-ownership semantics on the JVM using a faithful fake host; no Android runtime/emulator or physical-device execution of `OverlayChatCardsController` occurred. On-device rapid-arrival/expiry, rotation and theme-change visual verification of card ordering remains **DEVICE PENDING**.
