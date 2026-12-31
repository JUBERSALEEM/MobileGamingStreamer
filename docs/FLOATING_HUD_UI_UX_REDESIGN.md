# Floating HUD — Senior UI/UX Analysis and Redesign

**Scope:** the two floating surfaces shown over live gameplay — the normal transparent HUD pill and the expanded multi-option command card — plus the icon language, information architecture, state/gesture model, accessibility and performance that bind them.

**Status:** implemented on `arena/5d8f3871-mobilegamingstreamer`. Production release APK compiled successfully (CI `52945343334`). All new and updated overlay JVM tests pass, including Robolectric UI render tests; see *Verification and honest limits* at the end.

---

## 1. Executive summary

The previous overlay was built as a *settings panel that happened to float*. It mixed a dense eight-element status strip with a 560×420dp scrolling card containing five horizontally scrolling tabs plus a "merged" mode that stacked every section into one long page. STOP, mute and chat were all reachable only by scrolling through stream vitals and bitrate presets — the exact opposite of what a player needs during a live match.

The redesign reframes the overlay as a **two-level heads-up instrument**:

| | Normal state (`LiveDashboardView`) | Expanded state (`FloatingControlService.createPanel`) |
|---|---|---|
| Role | Glanceable live telemetry | Compact command deck |
| Geometry | Content-measured single horizontal capsule, ~44dp tall | One glass card, max **420×496dp**, fixed header (46dp) + 3 tabs (46dp) + 1 scrolling body + pinned action bar (56dp) |
| Surface | Smoked glass `0x960C0E14` (59% opaque, ~41% of the game visible) | Smoked glass `0xA60C0E14` (65% opaque) |
| Elements | **6**: status, watching, views, messages, duration, expand | **3 fixed tabs**: `CONTROL`, `AUDIO`, `CHAT`. No horizontal tab scrolling, no merged long page |
| Primary action | None (only expand; body tap folds to bubble) | 2-tap STOP **pinned on every tab**, Settings icon beside it |

Both surfaces share one vector icon system (`OverlayIcons.kt`), one translucent glass material (`FloatingGlassDrawable.kt`), and one high-contrast ink rule: **alpha belongs to the surface only; text and icons are always fully opaque.**

---

## 2. Diagnosis of the previous design

| Problem before | Why it mattered over gameplay | Design response |
|---|---|---|
| 8-element pill led by the launcher app icon and `LIKES` | App identity is already known to the person holding the phone; likes are a vanity metric that neither changes stream health nor requires action. Both consumed ~18% of the row and pushed real vitals toward the edge. | Removed both; six high-signal elements with even spacing and consistent icons. |
| 5 tabs (`STREAM`, `ASI`, `CHAT`, `AUDIO`, `SETUP`) in a `HorizontalScrollView` | Tab discovery required horizontal swiping while playing; tab labels competed with metric tiles for width. | Consolidated into 3 fixed-width, equal-weight tabs with icon + label and no horizontal scroll. |
| "Merged panel" toggle produced a single long vertical page | STOP and the audio switches scrolled out of thumb reach; a player had to hunt during a live broadcast. | Deleted the merged mode entirely. One body swaps on tab switch; header, tabs and STOP never move. |
| Mixed Unicode glyphs and tiny captions (`■`, `×`, `↻`, `↗`, `⚠`, `○`) | Inconsistent stroke weight and baseline; glyphs render differently across OEM fonts and at small sizes. | One 24dp-grid vector language with a uniform 2dp rounded stroke (`OverlayIcon`). |
| Theme-following dark ink on a translucent bar | A light theme put dark text over arbitrary game frames; contrast depended on what the game showed behind the glass. | Fixed smoked-glass fill with opaque white primary text and bright semantic accents, while theme palette still drives rim light/shade, separators, switches and destination rows. |
| Window focus handling tied to a hidden tab | A hidden chat panel could retain focus and steal game input. | Focus is granted **only** when `activeTab == CHAT && panel is VISIBLE`; every other state sets `FLAG_NOT_FOCUSABLE`. |
| STOP directly in the card body | A single accidental tap mid-match could end a broadcast. | STOP remains 2-tap confirmed (`StopConfirmation`) and is now permanently pinned in the action bar. |

---

## 3. Information architecture and hierarchy

### 3.1 Two-level disclosure

A floating control can never compete with the game for attention. Level 1 answers *"Is my stream alive and how is it doing?"* with zero interaction. Level 2 answers *"What do I change right now?"* with the fewest possible taps.

**Normal pill — 6 elements, left to right** (`FloatingPillLayout.ORDER`):

1. `STATUS` — dot + single lifecycle word (`LIVE`, `STARTING`, `RECONNECTING`, `STOPPING`, `ERROR`, `IDLE`). ASI detail is deliberately *not* duplicated here; its home is `CONTROL`.
2. `WATCHING` — eye icon + concurrent viewers.
3. `VIEWS` — play icon + total views.
4. `MSGS` — chat icon + message count.
5. `TIME` — clock icon + confirmed live duration.
6. `EXPAND` — one 40dp chevron glass button opening the deck.

Unavailable values read `—`, never `0`. Viewer and view counts are gated on the active broadcast so a stale session cannot display live numbers. The pill never contains STOP.

### 3.2 Expanded deck — 3 fixed tabs

| Old section | New home | Simplification |
|---|---|---|
| `STREAM` | `CONTROL` | Title, destination, connection status, 2×2 numeric tiles (`WATCHING`, `VIEWS`, `MESSAGES`, `DURATION`), 3-tile vitals row (`PREPARED`, `CODEC FPS`, `BITRATE`), destination rows, 4 compact bitrate presets, refresh/recheck chips. |
| `SETUP` | `CONTROL` + pinned Settings icon | Deep encoder/site setup belongs to the app; the deck keeps only in-session requests and a one-tap Settings handoff (`openAppPage("SETTINGS")`). |
| `ASI` | `CONTROL` | The two decisions a player can make mid-stream — adaptive bitrate auto-toggle and ASI Control Center handoff — sit at the bottom of `CONTROL` with honest observation text. |
| `AUDIO` | `AUDIO` | Three icon-led switch rows (local speaker, stream audio, microphone), the existing live DSP editor (`FloatingAudioPanel`), and the honest mixing/routing footer. |
| `CHAT` | `CHAT` | One chat surface with focus only while this tab is visible; layer-2 chat cards remain independent of the deck. |

Only one `ScrollView` exists in the card. Switching tabs replaces that body's single child and resets scroll to top — the card can never become a long scrolling page, and the header, tab strip and STOP action bar are structurally outside the scroll container.

---

## 4. Iconography and placement

`OverlayIcons.kt` defines one Canvas-drawn vector set on a 24dp grid with a uniform 2dp rounded stroke and matching cap/join. No asset files, no Unicode fallback, no OEM font drift. `setColor()` updates stroke, fill and halo together so tab selection is a single-state change.

| Placement | Icon / element | Rationale |
|---|---|---|
| Pill left | Status dot + word | The only safety-critical signal; always first in reading order. |
| Pill middle | Eye → Play → Chat → Clock, each left of its value | Icon acts as a pre-attentive label; opaque value auto-sizes so narrow screens shrink text without hiding a metric. |
| Pill right | Single chevron-down glass button | One unambiguous entry to the deck; distinct from the glass body, which folds back to the bubble. |
| Card header left | Mint status pulse + "STUDIO HUD" + lifecycle line | Identity and live truth stay visible on every tab. |
| Card header right | Minimize (chevron-down), Hide (close), 40dp each | Exit gestures live together in the top-right, away from the thumb's STOP zone. |
| Tab strip | Sliders (`CONTROL`), speaker (`AUDIO`), bubble (`CHAT`) left of 10dp bold labels | Selected tab gets a brighter glass fill + opaque white icon/label; unselected tabs use muted ink. Equal-width thirds eliminate horizontal scrolling. |
| Audio rows | Speaker, wave, mic at left of title; ON/OFF + 52×30 switch at right | Icon precedes the label, state word precedes the switch; the whole 46dp row is the touch target via `setOnClickListener { sw.performClick() }`. |
| Pinned action bar | Wide translucent danger-red STOP on the left, 44dp Settings gear on the right | STOP sits in the lower thumb zone on **every** tab; Settings is visually quieter and separated by 6dp so it cannot be mistaken for STOP. |
| Interruption banner | Warning copy + "RECONNECT CAPTURE" | Appears above the body only while capture is interrupted, routing to the app's consent flow without silently stopping the broadcast. |

---

## 5. State and gesture model

```
        tap bubble (idle)                     expand chevron
 [BUBBLE] ─────────────────► [CARD (3 tabs)] ◄─────────────── [PILL]
     ▲                          │   │   │                         │
     │ minimize / close         │   │   └── CHAT: focus only when  │ body tap /
     └──────────────────────────┴───┴─── visible                   │ collapse
                       collapseTarget(live, compact) ──────────────┘
```

- **Bubble ↔ pill ↔ card:** while live or starting, collapse from the card returns to the transparent pill (`CollapseTarget.PILL`); otherwise it folds to the bubble. The compact pill is never left blank.
- **Drag:** header (card) or whole glass body (pill/bubble) drags the corresponding WindowManager window; clamping reads the pill's *live* width (`widthOf = { compactParams?.width ?: width }`) so resizing after a render never strands it off-screen. Rotation and display changes re-clamp every overlay window.
- **Dismiss:** dragging the bubble to the dismiss target removes the overlay; permission loss only hides floating UI and never sends STOP or releases capture.
- **2-tap STOP:** the first tap arms `StopConfirmation` and relabels the button "TAP AGAIN TO CONFIRM STOP"; the second tap sends `requestStopForAttempt` (with an unscoped `requestStop` fallback if session identity is null) and a 6s completion timeout prevents a permanently disabled button.
- **Lifecycle truth:** `gatedByLifecycle(directPhase, directLiveConfirmed)` gates LIVE status, duration and viewer/view counts on both surfaces; recreating the overlay recovers `KEY_DIRECT_LIVE_CONFIRMED`, `KEY_LIVE_START` and `KEY_DIRECT_PHASE` rather than showing "STARTING" for a live stream.
- **Audio and ASI:** real service commands (`requestStreamAudioMutedForAttempt`, `requestMicMutedForAttempt`, `requestBitrateForAttempt`, `requestAutoBitrateForSession` with `EXTRA_ASI_SESSION` fencing) are unchanged; switch state is rendered from service truth, not from the last tap. Speaker mute ownership is restored on service destroy.

---

## 6. Accessibility

- **Contrast:** WCAG AA 4.5:1 for every primary and secondary text token over the smoked glass blended against both a pure black and a pure white game frame. `0x960C0E14` + opaque `#FFFFFF` measures **20.0:1** over black and **4.87:1** over white; `0xA60C0E14` measures **19.9:1** and **6.09:1**. The mint live pulse (`#6BE7C8`) exceeds 3:1 non-text contrast on both. All alpha lives on the drawable fill; `primaryText`, `secondaryText` and `danger` are `0xFF` opaque.
- **Touch targets:** 40–44dp icon buttons, 44dp expand control, 46dp minimum audio rows, 36–44dp action chips, 52×30 switches nested inside full-row click targets.
- **Screen readers:** status chip exposes lifecycle word plus ASI summary and the "codec output is local, not receiver playback" honesty note; each metric cell's `contentDescription` carries the full label even though the pill shows only a vector icon; tabs, switches and icon actions have explicit `contentDescription`; decorative icons are `IMPORTANT_FOR_ACCESSIBILITY_NO`.
- **Text scaling:** metric values auto-size (`9sp..statValueSp`), single-line with ellipsis; titles and connection lines are `maxLines`-bounded so no state can blow up the card height.
- **Destructive safety:** 2-tap STOP confirmation plus a state-aware label (`STOP LIVE STREAM`, `CANCEL STARTUP`, `STOPPING…`, `RETRY / OPEN SETUP`, `OPEN BROADCAST SETUP`).
- **Focus discipline:** `FLAG_NOT_FOCUSABLE` on every surface except the visible `CHAT` tab, where the IME needs focus; hiding or collapsing immediately restores `FLAG_NOT_FOCUSABLE`.

---

## 7. Performance over gameplay

- **No blur, no bitmap copy, no `FLAG_SECURE`:** `FloatingGlassDrawable` is one `Drawable` with a fill and a vertical light-to-shade hairline rim. Its `LinearGradient` shaders are rebuilt only in `onBoundsChange`, not per frame. The window uses `PixelFormat.TRANSLUCENT` with surface alpha only, so ~41% (pill) / ~35% (card) of the game frame passes through.
- **Cheap updates:** `LiveDashboardView.render()` caches last-rendered strings and the status word hash, so a 1s tick touches only changed TextViews. `pillWidthPx()` measures with `UNSPECIFIED` and never mutates cell layout params; `resizeCompactToContent()` returns immediately when width is unchanged.
- **Bounded work:** the card's 1s `sessionTicker` stops itself when the panel is hidden and uses `OverlayRefreshPolicy.intervalMs(...)` to back off under thermal constraint. Chat cards and the dashboard have independent, bounded refresh policies.
- **One hierarchy, not nested scrollers:** tab replacement avoids inflating five tab trees at once, removes nested `HorizontalScrollView` + `ScrollView`, and keeps window focus transitions to a single `updateViewLayout` call.
- **Theme parity without repaint storms:** preference changes repaint surfaces and reconcile theme-aware children (`ArcDestinationListView`, chat controllers, switches) without discarding live status or mute semantics.

---

## 8. Files changed

| File | Change |
|---|---|
| `overlay/OverlayIcons.kt` *(new)* | Shared 24dp vector icon set, `OverlayIconView`, 44dp `overlayIconButton`. |
| `overlay/FloatingGlassDrawable.kt` *(new)* | Translucent smoked-glass drawable with light-to-shade rim and subtle top sheen. |
| `overlay/FloatingDeckTabs.kt` *(new)* | 3-tab contract (`CONTROL`/`AUDIO`/`CHAT`), compact max bounds, default/fromTitle. |
| `overlay/FloatingPillLayout.kt` | 6-element transparent HUD contract (app icon + likes removed). |
| `overlay/LiveDashboardView.kt` | Rebuilt as content-measured translucent capsule with vector metrics, status chip, single expand affordance, no STOP. |
| `overlay/LiveDashboardMetrics.kt` | Fixed smoked-glass `forOverlay`, `HUD_PILL_ALPHA`/`HUD_CARD_ALPHA`, opaque AA text. |
| `overlay/FloatingControlService.kt` | Compact 3-tab deck; pinned header/tabs/STOP action bar; single swapped body; icon-driven audio rows; focus bound to visible CHAT; matching pill/bubble glass. |
| `app/src/test/.../overlay/` | Updated `FloatingCardStructureTest`, `FloatingPillLayoutTest`, `LiveDashboardLayoutTest`, `OverlayLegibilityTest`, `FloatingPillTest`; added `FloatingDeckContractTest` and an overlay-glass AA contrast test. |
| `scripts/test_arcstream_audio.py`, `scripts/test_capture_resize_recovery_wiring.py` | Updated structural checks to the new glass surface and `FloatingDeckTabs.Tab.CHAT.title` focus condition. |

---

## 9. Verification and honest limits

- **Python structural suite:** 500 tests, 0 assertion failures; 9 known `SystemExit` import errors from JVM-wrapper scripts that require a local Kotlin/JVM toolchain not present in this sandbox (identical to the pre-redesign baseline).
- **CI `52945343334` (`apk_only=true`, release):** SUCCESS — production release APK compiles and passes release gates.
- **CI `52944075976` (`verify_only=true`):** production, instrumentation and unit-test Kotlin sources all compile; 459 app unit-test XML suites and 33 scene-engine suites pass with **zero overlay test failures**, and the separate Robolectric UI render step passed all 4 of its XML suites. The step exits non-zero on 10 pre-existing, unrelated capture/stream-screen test assertions already present at base commit `6500b57` (`MultiStreamQualityContinuityTest`, `MultiStreamHeatAdvisoryTest`, `EncodedWorkloadGovernorTest`, `BitratePolicyTest`, `StreamScreenStructureTest`). Ten pre-existing `AsiCoordinator { ... }` test call sites that failed to compile under the current constructor were fixed with the named `onDecision =` argument so the full JVM suite could actually execute.
- **Not proven here:** there is no `adb`/physical device in this workspace, so real gameplay frame legibility, drag/IME feel, theme switching on hardware, and a visual screenshot of the new deck remain device-verification items. Static contrast math, compiled code and Robolectric render tests are evidence of correctness, not a substitute for holding the phone while playing.
