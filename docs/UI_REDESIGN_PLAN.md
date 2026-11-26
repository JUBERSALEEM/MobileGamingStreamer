# UI Redesign — "One Card Per Destination" (senior-developer plan)

Status: PROPOSED — mockups approved (`docs/mockups/redesign-a-live-single.png`,
`redesign-b-account.png`, `redesign-c-live-dual.png`). Implementation follows the
phases below, one phase per release, each phase shippable on its own.

## 1. Analysis — why the current UI feels complicated

The app grew feature-by-feature, so the LIVE page now mixes four different
jobs on one surface:

| Job | Where it lives today | Problem |
|---|---|---|
| Stream control (GO LIVE / END, status) | Stream control centre | Mixed with destination setup |
| Destination setup (YouTube, vertical feed, Custom RTMP, URLs, keys, resolution) | Output Layout (Settings) + inline fields + Broadcast Manager | Three names for the same idea ("destination", "output layout", "broadcast manager") |
| Account / sign-in (YouTube grant, RTMP vault) | Settings → Accounts + inline prompts on the Stream page | Mixed with streaming; the user asked for a dedicated ACCOUNT page |
| Scene / overlay / audio | STUDIO page, floating panel | Fine — already consolidated |

The confusion is **structural, not visual**: the user meets stream setup,
account state and diagnostics in the same scroll, with three different
card shapes doing one job. The fix is one repeated pattern, not more
polish on three patterns.

## 2. The target pattern (what the mockups show)

**One card per destination. Everything else follows from that.**

```
LIVE page                    ACCOUNT page                 STUDIO / SETTINGS (unchanged)
────────────                 ────────────                 (scenes + audio; encoder/theme/etc.)
[ status strip  ]            SIGN-IN
DESTINATIONS                 [ YouTube      MANAGE ]      SETTINGS keeps:
[ YouTube     (ON) ]         [ Custom RTMP  MANAGE ]        Output Engineering (encoder)
[ Custom RTMP (OFF) ]        DANGER                           Appearance, Diagnostics,
ℹ both ON = dual stream      [ Sign out everywhere ]          Advanced, About
[ GO LIVE / END ]                                             Accounts becomes ACCOUNT
[ LIVE STUDIO SETTINGS ]     [ LIVE STUDIO SETTINGS ]         (own dock-level route)
```

Rules that make it feel simple:

1. **Destination cards are the only place a destination is configured.**
   Tap the card body → one sheet: URL/key (Custom RTMP) or vertical-feed
   setup (YouTube). No more Output Layout vs Broadcast Manager vs inline
   fields — those routes fold into the sheet (Output Engineering keeps
   only encoder-level settings: bitrate, I-frame, encoder selection).
2. **The toggle ON/OFF is the whole model.** 1 destination ON = single
   stream. 2+ ON = dual/multi stream. A one-line caption states it
   ("Both switches ON = dual stream"), so nobody has to learn the term.
3. **Live state is shown in the same cards** (emerald dot "LIVE" per
   destination) — the aggregate badge strip sits above them.
4. **Sign-in lives only on ACCOUNT.** YouTube grant, RTMP vault, sign-out.
   The LIVE page never asks for a login; if a destination needs auth it
   shows "Link on the ACCOUNT page" and deep-links there.
5. **One primary action per state:** GO LIVE (idle) → END STREAM (live).
   Everything else is secondary text or a sheet.

## 3. What gets REMOVED from the user's path (fold, don't delete)

- Settings → Output Layout → becomes the destination cards themselves.
- Settings → Broadcast Manager (metadata) → a "Details" row inside the
  YouTube card sheet (title/privacy before going live).
- Settings → Accounts hub → becomes the ACCOUNT page (dock-level route
  `ACCOUNT`; existing deep links keep working, same as SCENES/AUDIO).
- The inline "link a channel" prompts on the Stream page → replaced by
  the deep-link row above.

Nothing is deleted outright: every existing route keeps working for one
release (redirect), then the old routes are removed in Phase 4.

## 4. Phases

### Phase 1 — ACCOUNT page (ship alone, smallest risk)
- New `AccountPage` in the dock style: YouTube card (sign-in state,
  MANAGE → existing grant flow), Custom RTMP card (vault state, MANAGE →
  existing server list), Sign-out-everywhere (danger, existing revoke).
- `clayNavItems` gains ACCOUNT as a fourth dock item; back-press
  normalisation updated; `EXTRA_OPEN_PAGE` gains "ACCOUNT".
- LIVE page drops its inline sign-in prompts → deep-link row instead.
- Tests: structure pins (dock has ACCOUNT, no sign-in UI on LIVE),
  deep-link tokens, back-press normalisation.
- Acceptance: every sign-in task completes from ACCOUNT alone.

### Phase 2 — Destination cards on the LIVE page
- Replace the control centre's destination summary with the two/three
  cards (YouTube, YouTube Vertical, Custom RTMP) — toggle + status dot +
  one line. Vertical feed appears only when YouTube is ON (it is a
  YouTube sub-destination) as its own card.
- The "N ON = dual/multi" caption derives from the toggle count.
- GO LIVE / END STREAM unchanged (same service calls, same preflight).
- Tests: DestinationRouting still decides SHARED_ENCODER vs INDEPENDENT
  (unchanged); new UI pins for card presence + caption wording.
- Acceptance: starting a single, dual and multi stream is possible
  entirely from the LIVE page.

### Phase 3 — Destination sheets (setup folds into the cards)
- Tap card → bottom sheet with exactly that destination's fields
  (URL/key for RTMP with vault save; vertical-feed prerequisites +
  backup-ingest steps for YouTube Vertical; title/privacy for YouTube).
- Output Layout and Broadcast Manager routes redirect to the cards;
  Output Engineering stays in Settings (encoder only).
- Tests: redirect pins, sheet structure pins, PhaseM prerequisite tests
  keep passing unchanged (policy layer untouched).
- Acceptance: no route requires visiting Settings to configure a stream.

### Phase 4 — Cleanup and naming pass
- Remove redirected routes + dead composables; rename user-facing strings
  to the one vocabulary: destination, stream, account.
- Diagnostics/Appearance/Advanced stay in Settings.
- Full harness + device pass; release notes document the new map.

## 5. Non-goals (explicit)

- No changes to the streaming engine, DestinationPlanCodec, routing, or
  the chat/floating systems — this is strictly presentation + navigation.
- STUDIO (scenes/audio) and the floating HUD are out of scope; they were
  already consolidated and the HUD was just redesigned (0.5.30).
- No new settings. If a control is not about destinations, accounts,
  encoder or appearance, it stays where it is.
