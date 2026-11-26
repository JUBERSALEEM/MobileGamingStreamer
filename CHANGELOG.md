## 0.5.39-dev — Device feedback: quota truth, tabbed floating card, templates, new icon

### Fixed
- **False "quota limit reached" (device-reported).** The app's local safety cap was 1,000 units/day — a realistic day (provisioning + transitions + metadata + thumbnail + stats) peaks near 900, so GO LIVE could be refused while YouTube's real pool had balance (the Account ledger showed 569/10,000). The cap is now 3,000 (still far under Google's real 10,000/day), and the message says honestly that it is the APP's guardrail, not YouTube's own limit, with the ledger on the Account page.
- **Lag-free overlay polish.** The floating chat log no longer re-renders while its window is hidden; renders resume on show.

### Changed
- **The floating big card is now three tabs — STREAM / CHAT / SETUP (device ask).** The old single tall card stacked stats, bitrate chips, controls and chat below the fold (chat invisible in landscape). STREAM keeps the live stats + one-tap STOP, CHAT carries the full chat (link, send, float-out), SETUP keeps bitrate requests, the three audio switches and app settings. The active tab wears the accent colour.
- **Main cards now show the color wash even on the default plate (device ask: "cards didn't adapt").** A gentle rose wash (light) / deep rose (dark) is drawn over the clay material and under the content; picking a plate changes the wash. The light theme is also richer — warm blush paper, peach-cream cards, warmer accent soft, warm floating stat pills — with every text contrast value untouched.
- **Thumbnail: pick up to 4 MB.** The chosen image is re-encoded and stepped down (JPEG quality ladder) to fit YouTube's hard 2 MB upload limit automatically; the sheet says exactly that.

### Added
- **10 broadcast templates seeded on first load (device ask).** BGMI Ranked/Custom Rooms, Free Fire, Valorant Mobile, Warzone Mobile, GTA V RP, Minecraft, Fortnite, Clash of Clans, Ludo King — each with title/description/hashtags/game preset. Flag-guarded: your own presets and deletions always win.
- **Game quick picks.** The game-name field now offers one-tap picks for the games mobile streamers actually play (BGMI, PUBG Mobile, Free Fire MAX, Valorant Mobile, Warzone Mobile, Fortnite, Minecraft, GTA V, Clash of Clans, Ludo King, Among Us, Roblox).
- **Professional defaults.** Fresh broadcasts now carry a default title, a description with hashtags, and a tag line before you edit anything.
- **New app icon and brand mark** (the red gamepad + LIVE mark you supplied) across the launcher, in-app header, floating bubble and the status-bar silhouette.
- **docs/SCENE_LAYOUT_PLAN.md** — the Streamlabs/OBS-pattern scene upgrade plan (source ordering, shared sources, transitions, Studio Mode, widget sources, graphics layers, stinger) as agreed groundwork; plan only, nothing shipped.

### Compatibility
- GO LIVE, dual streaming, destination cards/sheets, the layout card, adaptive bitrate and the 0.5.37/0.5.38 fixes are unchanged. Seeded templates appear only when you have no presets of your own.

### Reported limitations
- NOT DEVICE VERIFIED — the tabbed floating card in landscape, the richer light theme on a real screen, the new launcher icon, template seeding, and a real GO LIVE under the raised guardrail need a phone glance.

## 0.5.38-dev — Professional YouTube pipeline + white & cream by default

### Fixed
- **The Live page's GO LIVE trigger and plan line update instantly (device-reported).** Derived values (GO LIVE plan line, per-destination profile rows, readiness gate, layout card) were re-derived on a 1.5 s background ticker while the user changed quality/profiles/destinations, so the page felt one beat behind. Every mutating action now re-derives the page the moment the change lands.

### Changed
- **2K (1440p) 60 fps is the default quality (device ask).** The Live page's default request and the default per-destination profile are now 2K60 instead of 1080p30. Auto selection still starts from what the device actually advertises — capped to the measured upload speed — so a capable device now opens at 2K60 and a weaker setup steps down with the reason shown before GO LIVE.
- **The app opens WHITE & CREAM by default (device ask).** Fresh installs get the warm white/cream claymorphism paper (surfaces, cards and the 3D clay shadows retuned warm; text/semantic colours keep their tuned contrast). Dark remains a choice, and an explicitly saved System/Dark preference is still honoured.
- **Main cards follow the color plates dynamically (device ask).** A chosen plate now washes the main cards with a gentle accent tint (drawn over the clay material, under the content — every text/status contrast unchanged); the default plate stays untinted.
- **Enlisting a destination asks first (device ask).** Turning a destination card ON now opens its setup sheet immediately (keys/privacy/quality — the "ask"), instead of silently enabling it.

### Added
- **The professional YouTube metadata pipeline (device ask).** Until now the session shipped a hard-coded description and kept tags/category/game name/thumbnail local-only. For a NEW broadcast the app now writes the full metadata to YouTube: your description, tags, category (Gaming/Entertainment/Music/Education/People & Blogs/Science & Tech) and game name (a tag plus a visible "Game:" line in the description) via `videos.update`, and your custom thumbnail via `thumbnails.set` — both best-effort behind the same quota guardrail, never session-fatal. A REUSED broadcast keeps the title/description you tuned in YouTube Studio; only the thumbnail is still uploaded there. The YouTube sheet states exactly this and gained Category and Thumbnail controls (a picked image is re-encoded to ≤1280 px JPEG in app storage before upload; ≤2 MB enforced).

### Compatibility
- GO LIVE, dual streaming, destination cards/sheets, adaptive stats, LIKES, the layout card and the 0.5.37 fixes are unchanged. Existing users' saved theme/profiles/selections are respected.

### Reported limitations
- NOT DEVICE VERIFIED — the 2K60 default on real hardware, the white/cream look, the plate card wash, the enable-ask popup, and the metadata/thumbnail uploads on a real channel need a phone glance (quota: metadata write 50 + thumbnail 50 units per broadcast).

## 0.5.37-dev — Color plates + device-reported stream-start & crash fixes

### Fixed
- **A configuration change could kill the app mid-stream (device-reported).** The floating dashboard's rebuild-on-rotation ran on the main thread and an exception there (unsettled display metrics, a rejected window mid-teardown) crashed the whole process — the overlay AND the live stream with it. The rebuild is now fully guarded: an unsettled display skips the tick, a rejected window rolls back to a clean state, and nothing can escape to the looper. The stream survives rotation, fold and density changes.
- **Weak uplinks could never reach a sustainable bitrate (device-reported: stuck CONNECTING, stream partially started or not started).** The Auto-bitrate governor's floor was the profile minimum (up to 10–18 Mbps), so on a slow upload it stopped descending at a rate the network could never carry and YouTube never confirmed LIVE. The floor is now the global minimum: sustained measured starvation descends below the profile minimum (every such step says so in its proof line), reaching a rate the uplink can carry.
- **Rapid descent while LIVE is unconfirmed.** While YouTube has not yet confirmed the broadcast, down-hysteresis collapses to one sample with a short cooldown — a starving session reaches sustainable ground in about a minute instead of after the 3-minute confirmation window.
- **The LIVE confirmation window adapts to delivery evidence.** The old fixed 3-minute deadline failed a session whose upload was demonstrably still sending. Now moving bytes keep a moving window (capped at 10 minutes), a send that freezes for two polls fails fast with "data stopped reaching YouTube", and the waiting status shows the measured send rate ("Sending ≈X kbps of Y target") so a slow upload is visible instead of mysterious. Nothing is claimed without the measured number.

### Changed
- **One simple layout choice on the Control Centre (device ask).** A new "Stream layout" card right after your destinations: **Landscape** (one wide stream), **Portrait** (one vertical stream), or **Dual** (wide + vertical at once) — plain words, no resolution/fps/bitrate decisions. It drives the same saved profiles the advanced workspace uses, marks what is currently active, warns when Dual still needs the vertical feed key, and says honestly that it applies to your next GO LIVE. Everything technical (per-destination orientation lanes, profile editor, streaming modes) remains unchanged on the advanced workspace page.
- **Quality selection got a memory and plainer words.** Auto now starts at what your device advertises capped to the upload speed it measured last session (network memory), so a weak connection doesn't open at the top of the ladder and starve; the per-destination profile editor is labelled "advanced" with the mode card explained as the one control most people need.

### Added
- **Color plates (Appearance → Color plate).** Six curated accent palettes — Clay (default, the shipped rose), Violet, Ocean, Emerald, Sunset, Midnight — recolor the app's accent system in one tap, in both light and dark mode: in-app buttons, switches and highlights; the floating dashboard's LIVE dot, icon disc and brand badge gradient; and the glass edge stroke on the floating chat log and chat cards. Surfaces, text and semantic statuses stay ProGlass clay, so a plate changes the personality without ever trading readability (contrast is test-enforced: body text ≥4.5:1, labels on accent ≥3.0:1). The picker shows live swatch dots per plate, marks the active one, and the choice persists; floating surfaces rebuild the moment the plate changes.

### Compatibility
- The default plate (Clay) reproduces the shipped palette exactly — with no plate selected nothing changes visually. GO LIVE, dual streaming, destination cards/sheets, adaptive stats, LIKES and the top-center chat default are unchanged.

### Reported limitations
- NOT DEVICE VERIFIED — plate switching and the instant floating-dashboard/chat-glass rebuild need a phone glance.

## 0.5.36-dev — Live LIKES on the HUD + BGMI-safe chat position

### Added
- **LIKES, live-synced (device ask).** The floating HUD now shows a LIKES stat beside WATCHING/VIEWS — the video's accumulated like count read from the SAME videos.list poll that already feeds watching/views (zero extra quota), refreshed at the same adaptive pace. It appears on the compact pill (new LIKES cell between WATCHING and VIEWS), in the expanded card's LIVE tiles, and on the Live page's stats line ("Watching now: N • N likes • N views total"). It reads "—" until YouTube publishes a count, never a fake zero. Display-only by design: the Data API has no free "like" action to wire a button to.

### Changed
- **Floating chat log moved to TOP-CENTER (device ask).** The old default (top-left) sat on BGMI's minimap and fought the moving aim cursor. The new default is horizontally centered at the top edge — the one strip BGMI's HUD leaves free (minimap top-left, kill feed top-right, thumbs the bottom corners, cursor around the centre) and the natural reading eye-line. A position-scheme bump re-defaults an existing install ONCE; after that your own drag position persists exactly as before. Dragging and position memory are unchanged.

### Compatibility
- The compact pill now carries eight elements (app icon, status, WATCHING, LIKES, VIEWS, MSGS, TIME, expand) — nothing hidden; the dense fit stage still shrinks the chrome if a narrow screen would clip. GO LIVE, dual streaming, destination cards/sheets, adaptive stats and the chat root-cause fix are unchanged.

### Reported limitations
- NOT DEVICE VERIFIED — the LIKES pill and the top-center chat default need a phone glance; drag the log anywhere else if you prefer your own spot (it persists).

## 0.5.35-dev — YouTube Live Chat root-cause fix: correct API endpoint (device-confirmed working)

### Fixed
- **YouTube Live Chat now connects (root cause).** Every `liveChatMessages.list` / `liveChatMessages.insert` call used the unrouted path `/youtube/v3/liveChatMessages`, which Google answers with its HTML 404 page — chat could never connect (the endless RECONNECTING `non_json_gateway` loop). Both operations now use the documented route `/youtube/v3/liveChat/messages` (official Live Streaming API reference + Google's own generated client), centralized in one route constant so GET and POST can never drift. Device-confirmed: chat messages, live watching/views and timestamps all work.
- **Honest, evidence-based connection diagnostics.** A non-JSON response is no longer blamed on a VPN/proxy without proof. The transport now captures safe response evidence (content type, `Server` header, redirect-target host — never tokens, keys or ids), redirects are never followed, and the message states exactly what is known: redirected to another host → likely intermediary; non-Google server header → possible intermediary; Google's own edge answering 404 → wrong route or missing resource; otherwise origin unconfirmed (VPN suggested only as a thing to try). Provisioning and stats diagnostics carry the same evidence.

### Changed
- **Endpoint regression tests.** Exact GET/POST URL-equality tests, parameter-encoding tests, a legacy-path trap (any `/liveChatMessages` route call fails loudly), a redirect/never-followed transport contract test over a raw local socket, and the 400/401/403/404/429/500 status matrix. Every chat test fake and the mock API server now answer ONLY the documented route.

### Compatibility
- GO LIVE, dual streaming, destination cards/sheets, adaptive stats and every v0.5.34 surface are unchanged; the chat recovery policy (bounded backoff, terminal errors, quota halt) is unchanged.

### Reported limitations
- Google accounts with multiple YouTube channels: there is no channel picker yet — streaming and chat always use the grant's active channel (they cannot disagree with each other). Scoped as a separate future item.

## 0.5.34-dev — Redesign phases 2–4: destination cards + sheets, retired pages

### Added
- **Destination cards on the Live page (redesign phase 2).** ONE card per destination — YouTube, YouTube Vertical (once its ingest + key are set up), and every Custom RTMP server — each with a real ON/OFF toggle and a per-card LIVE dot parsed from the broadcast service's own outputs line. The caption under the cards says the count in plain words: "1 destination ON — single stream.", "2 destinations ON — both get the same stream (dual)."
- **Destination setup sheets (phase 3).** Tapping a card opens that destination's only settings surface: the YouTube sheet carries the stream details (title/description/privacy sent to YouTube), the local-only metadata + metadata presets, the vertical-feed toggle, and that destination's own quality profile; the Custom RTMP sheet keeps the vault fields (name / server / key, saved key never displayed) plus its quality profile; the vertical sheet deep-links the Account page.
- **Adaptive stats sync (device-reported).** The WATCHING/VIEWS control plane no longer crawls at a fixed 60 s: 15 s during the first 3 minutes of a live session, 30 s steady, and 90 s only after 3 consecutive failed polls (quota-safe: ≤ 240 polls/hour at the cap).

### Changed
- **Output Layout and Broadcast Manager are retired (phase 4).** Both routes redirect to the Live page; the Settings page no longer lists them. The streaming mode (Auto / High Quality / Performance / Custom) moved to Output Engineering, where the encoder settings live. Destination setup vocabulary is now one set: destination / stream / account.
- **Chat gateway guidance (device-reported).** The RECONNECTING line for an intercepted path now says exactly what to do: "The path to YouTube returned an invalid response (HTTP 404 — a VPN/proxy is intercepting it). Chat keeps retrying — turn the VPN off or switch Wi-Fi/mobile data to connect." Chat never dies on it.

### Compatibility
- The `OUTPUT_LAYOUT` / `BROADCAST_MANAGER` route tokens still resolve (deep links, process-death restore) — they land on the Live page instead of rendering the retired pages.
- GO LIVE, the dual-stream engine, per-destination profiles, presets and vault keys behave exactly as before; the toggles reuse the same callbacks GO LIVE uses, so the cards cannot disagree with GO LIVE.

### Reported limitations
- **NOT DEVICE VERIFIED** — card toggles, sheets, redirects and the adaptive stats cadence need a phone glance.

## 0.5.33-dev — Redesign phase 1: ACCOUNT is a dock destination

### Added
- **The dedicated ACCOUNT page (redesign phase 1).** The dock now carries FOUR destinations — Live, Studio, **Account**, Settings. Every sign-in task lives on the Account page: YouTube link/unlink (the same grant flow), Custom RTMP server vault (add / edit / delete / enable), and the dual vertical-feed settings. This implements the first phase of the approved one-card-per-destination redesign (`docs/UI_REDESIGN_PLAN.md`, mockups `docs/mockups/redesign-{a,b,c}*.png`).
- Back behaviour follows the dock-page rule: the page's back arrow and the system back both return to the Live page.

### Changed
- **Settings no longer lists Accounts & Integrations** — that row moved to the dock. Settings keeps streaming-setup links, Output Engineering, Appearance, Diagnostics and Advanced.
- Privacy-policy prose, the overlay client-ID hint, and page docs now point at the Account page instead of "Settings → Accounts & Integrations".

### Compatibility
- The `ACCOUNTS` page token is unchanged: every existing deep link (`EXTRA_OPEN_PAGE=ACCOUNTS`), process-death restore, and the connect/edit deep-links from Settings' streaming-setup slot keep landing on the page.

### Reported limitations
- **NOT DEVICE VERIFIED** — dock layout with four items and the new back behaviour need a phone glance.

## 0.5.32-dev — Chat gateway fix, zoom saturation, overlay independence, bigger pill, redesign plan

### Fixed
- **The chat "ERROR: YouTube API HTTP 404: <!DOCTYPE html>…" is understood and survivable.** An HTML body means the call never reached YouTube's API — a VPN, proxy or captive portal intercepted it. The app now classifies a non-JSON response as a gateway interception, shows one honest line ("retrying — a VPN/proxy is likely intercepting"), keeps retrying with backoff, and never dumps raw HTML into the panel or halts the session. Real YouTube JSON errors still behave exactly as before (including the bounded liveChatNotFound re-resolve).
- **Zooming the pill high no longer clips it.** The rendered zoom now saturates at the screen fit (the requested zoom is still saved and comes back once the dense stage shrinks the base row), so the scaled row can never hang off the window edge.
- **The floating overlays are independent of the screen again.** No overlay window is FLAG_SECURE any more — a secure window made Samsung (and similar) ROMs refuse screenshots entirely while an overlay was visible. The full panel also stays non-focusable (it has no text field), so the game keeps key input and everything outside the overlays stays tappable. Screenshots and screen interaction work with every overlay up.

### Added
- **A bigger floating pill** (on top of 0.5.30's restyle): 54 dp tall, 32 dp icon badge, 14 sp values, 10 sp captions, 10 dp per-pill padding, 6 dp gaps, and a wider expand target — the button width grew (~46 dp on a normal phone).
- **The redesign plan + approved mockups** (`docs/UI_REDESIGN_PLAN.md`, `docs/mockups/redesign-{a,b,c}*.png`): one card per destination, a dedicated ACCOUNT page, toggle-count = single/dual/multi. Four implementation phases follow in coming releases.

### Reported limitations
- **NOT DEVICE VERIFIED** — the gateway path needs a VPN-on test, the zoom cap a high-pinch test, screenshots a Samsung check.

### Redesign plan (senior-developer analysis, to implement in phases)
- **Pattern: one card per destination.** The LIVE page shows YouTube / YouTube Vertical / Custom RTMP as clay cards with an ON/OFF toggle and a live dot; 2+ ON = dual stream, all ON = multi (one caption states it, no jargon). Tap a card to configure it — Output Layout and Broadcast Manager fold into those sheets; Output Engineering keeps encoder-level settings only.
- **A dedicated ACCOUNT page** (dock-level) owns all sign-in: YouTube grant, Custom RTMP vault, sign-out everywhere. The LIVE page never asks for a login — it deep-links to ACCOUNT.
- Phases: (1) ACCOUNT page, (2) destination cards on LIVE, (3) destination sheets folding in Output Layout / Broadcast Manager, (4) cleanup + vocabulary pass. See `docs/UI_REDESIGN_PLAN.md` for scope, tests and acceptance per phase.

## 0.5.31-dev — LIVE confirmation retries the whole window; pinch-to-zoom floating pill

### Fixed
- **"Waiting for YouTube LIVE confirmation (status=ready)" no longer hangs while the stream runs.** The LIVE-transition request budget was 5 attempts (~75 s) — and it was consumed even when the call was skipped by the quota guardrail or died on a network error. With an Autostart-off dual broadcast, the transitions could all fail while YouTube was still settling its ingest, after which the app polled "status=ready" until timeout with no transition ever succeeding. Transitions are now retried across the whole 180 s verification window (12 attempts, one per poll), and only a call YouTube actually answered consumes an attempt. Once the ingest settles, the next transition flips the broadcast live and the app confirms LIVE.

### Added
- **Pinch-to-zoom on the floating pill.** Two fingers pinch the pill bigger or smaller (0.8×–2.5×) in place — chrome and text zoom together, touch targets grow with them, and the size is remembered across sessions, rotations and rebuilds. The dense fit stage still watches the ZOOMED width, so all seven elements stay on screen at any zoom. Single-finger drag and tap behaviour are unchanged, and a pinch never accidentally folds the pill.

### Reported limitations
- **NOT DEVICE VERIFIED.** Both fixes are JVM-tested and structure-pinned; the LIVE flip and pinch ergonomics need a phone check on a dual broadcast.

## 0.5.30-dev — Floating HUD: 3D claymorphic per-stat pills, sized up

### Added
- **The floating live pill now uses the claymorphic floating-HUD design pack.** Every element is its own opaque 3D clay pill on a transparent row: the app icon a rose-red clay circle (`#FF5874 → #E11D48 → #BE123C`), the status chip and each stat (WATCHING / VIEWS / MSGS / TIME) a dark slate 3D clay stadium with highlight bevel and specular rim (Light theme gets a light-clay equivalent so its dark text keeps contrast), and the expand control a round clay button. Opaque pills keep the values readable over any game frame. LIVE / ERROR colour rides the status text.
- **Sized up — "a little big, not too small".** Normal pill 46 → 50 dp tall, icon badge 24 → 30 dp, stat values 11 → 13 sp, captions 8 → 9 sp, per-pill padding 3 → 8 dp, gaps 4 → 5 dp. The dense stage (42 dp / 11 sp) stays the automatic fit-safety net, so all seven elements still fit the smallest screens — nothing is ever clipped or hidden.

### Reported limitations
- **NOT DEVICE VERIFIED.** JVM-tested and structure-pinned; the clay look and the new sizing need a glance on a real phone over a bright game frame.

## 0.5.29-dev — Multi-stream fixed: YouTube dual-ingest policy, Autostart/LIVE request, honest dual status

### Added
- **Dual-stream ingest policy that YouTube accepts.** The horizontal feed keeps YouTube's PRIMARY ingest; the vertical feed uses the BACKUP ingest (b.rtmps.youtube.com) with its own second stream key. Setup steps and docs updated to say exactly which URL to copy.
- **Dual broadcasts request LIVE themselves.** Dual broadcasts are created with Autostart off (Studio's vertical-layout editor requires it), and when the horizontal feed is live on the wire the app starts the YouTube LIVE transition once per session — an Autostart-off broadcast can now actually go live.
- **RECONNECTING is its own honest status** (top bar, Live page, floating pill): at least one output is retrying its transport; a partly-live running session still shows PARTLY LIVE.
- **Reconnect episodes report themselves**: "output reconnecting, attempt N of 5" diagnostics and a recovery entry when the output is live again.
- **Manual RTMP in Output Layout**: visible card, enable toggle, and key counts in the session summary; the Custom RTMP manual leg resolves from the live server before it is saved.

### Fixed
- **The vertical feed can no longer be saved against YouTube's primary ingest** — save and GO-LIVE preflight refuse it with a clear message. Two ingestions on the primary URL produce YouTube's "More than one ingestion is using the primary URL" error, which is what kept the vertical feed stuck on "connecting…" on device.
- **The false "YouTube vertical connecting…" tail is gone from LIVE lines.** The legacy single-output secondary driver (which never runs in dual mode and sits at "connecting" forever) no longer leaks into dual notification/status aggregates; dual lines are built only from the engine's real per-output state.
- **Custom RTMP no longer defaults to YouTube's primary ingest** — a pre-filled server field made Custom sessions collide with YouTube's own primary ingestion.
- Reused dual broadcasts keep their stored Autostart setting; only newly inserted broadcasts receive the dual Autostart-off value.

### Reported limitations
- **NOT DEVICE VERIFIED.** The multi-stream fixes are JVM-tested and structure-pinned; a phone test must re-enter the vertical feed with YouTube's BACKUP ingest URL (b.rtmps) and confirm both feeds go live on one broadcast.
- The saved vertical URL from an older build will be refused at GO LIVE with instructions — that refusal is the fix working.

## 0.5.28-dev — Simplified three-page UI, dual-output reconnect, floating total-message chat

### Added
- **Three dock pages: LIVE · STUDIO · SETTINGS** (approved mockups, `docs/mockups/`). Scenes + Audio merged into ONE Studio page with a clay segmented control; both halves keep their full screens. Dead routes removed: the orphan Tools page and the hidden StudioHome landing page.
- **QUICK AUDIO on the Live page.** Stream-audio and microphone mutes, wired to the same broadcast-service paths the floating panel uses. The local speaker mute stays floating-panel-owned (a second owner could double-apply).
- **Floating total-message chat window** (`FLOAT` button in the panel's chat section). A separate draggable overlay window with the SESSION-total header, every message the chat bus holds, auto-scroll, persisted position, and per-provider connection dots (`YT● TW●`) — readable while gaming. Glancing cards pause while it is open. Read-only by design; sending stays in the panel.
- **Bounded dual-output reconnect** (`DualReconnectPolicy`). A dropped dual feed is no longer dead forever: transport failures retry on that output alone (5 attempts per episode, 2 s → 30 s backoff, mirroring RootEncoder 2.8.1's own `reTry`), the sibling output is untouched, and a reconnected output must re-earn LIVE. Encoder, capture and internal failures are still not retried; startup stays all-or-nothing.

### Fixed
- **Dual sessions now receive WATCHING, VIEWS and TIME.** The YouTube stats/lifecycle worker started only on the shared-encoder path, so a dual session showed "—" and "--:--" forever. The dual start path runs the same control plane.
- **PARTLY LIVE is honest in-app.** A running partly-live dual session showed an amber "CONNECTING" pill; it now shows PARTLY LIVE (top bar, Live page, accessibility announcement) and can never degrade to ERROR because of the failed output's wording.
- **A reconnected dual transport is usable again.** The pipeline caches its own SPS/PPS and re-declares them on the new socket before requesting a keyframe; `mediaReported` resets so LIVE can be re-earned.
- **The floating pill never clips and never hides a metric.** The window is content-sized and re-measured every render; when values grow past the screen fit, a dense chrome set takes over so all seven elements (icon, status, WATCHING, VIEWS, MSGS, TIME, expand) stay visible.
- **The panel chat header shows the session total** (not the capped ring size that froze at 100), and the panel log renders every buffered message instead of the last 30.
- **Local JVM verification fully restored** (2,183 tests green), and a new whole-tree syntax balance guard covers the Android files the harness census excludes.

### Reported limitations
- **NOT DEVICE VERIFIED.** All changes are JVM-tested and structure-pinned; streaming behaviour needs a phone soak test (airplane-mode toggles against a dual session).
- CI builds the distributable APKs (`android-build.yml`); this repository's pre-release publisher attaches them to GitHub releases.

## 0.5.27-dev — Claymorphism UI redesign: control centre, Output Layout, Broadcast Manager, themes, diagnostics

### Added
- **Compact Stream control centre.** The Stream tab now shows destination summary, broadcast info, current scene, pre-flight readiness and GO LIVE — technical settings moved to Output Layout / Output Engineering.
- **Output Layout (Settings → Output Layout).** Independent expandable cards per destination with the exact Settings pill toggle, per-destination resolution, frame rate, orientation, bitrate and scaling, plus encoder selection. OFF excludes from GO LIVE; ON but disconnected retains settings but is not ready.
- **Metadata / Broadcast Manager (Settings → Metadata).** Title, description and privacy are sent to YouTube via the existing `liveBroadcasts.insert` (same OAuth grant, no new scopes). Tags, category, game name and thumbnail are local-only presets (the broadcast API has no fields for them). RTMP sends no metadata — the UI says so.
- **Persistent Appearance (Settings → Appearance).** Dark, Light and System clay themes, saved on device and applied app-wide via the existing complete palettes.
- **Stream Diagnostics (Settings → Diagnostics).** Genuine session telemetry (capture, bitrate, FPS, drops, reconnects, encoder/network, audio) with "—" for unavailable metrics. No keys, tokens or credentials shown.
- **Advanced Settings (Settings → Advanced).** Bitrate governor, I-frame interval and visual-mode link — only settings the engine honours.
- **Floating bar enhancements.** App icon tap opens the expanded dashboard; game, destination, resolution and FPS ride the pill's info line without new columns. Dragging, position persistence and `FLAG_SECURE` capture exclusion were already present and are preserved.

### Fixed (dual-output startup, pre-release build)
- **LIVE now requires media.** A destination shows LIVE only after its RTMP publish is accepted and video has actually been written to its socket. An accepted connection alone shows "connected, waiting for media".
- **Static screens keep feeding the encoders.** The last frame is re-sent at no less than 10 per second, and presentation times stay monotonic on one clock, so an output no longer stalls when the screen does not change.
- **Microphone access is checked before a dual session starts,** and the message names the step to take.
- **Failure messages name the destination and say what to check** (stream URL and key, network, lower resolution or frame rate, screen capture). Secrets and URLs are never shown.
- **The startup deadline names each destination** as "did not connect" or "connected but sent no video".
- Audio capture start failures in a dual session now name the microphone and the other-app check instead of a generic refusal.

### Reported limitations
- Streaming start remains **NOT VERIFIED** on a physical device (user-reported: combined workflow not starting). The UI shows only genuine service-confirmed states and never fabricates LIVE, FPS, bitrate or viewer counts.
- YouTube tags/category/game/thumbnail cannot be sent via `liveBroadcasts.insert`; they are local presets only.
- Dual-output with different profiles remains refused by the engine (same-profile multi-destination only) — unchanged from 0.5.26.

## 0.5.26-dev — Per-destination output settings + single-row live dashboard

### Added
- **Independent per-destination output profiles.** Each destination now owns
  its own orientation, resolution, frame rate, video bitrate/codec/encoder,
  audio codec/bitrate/sample rate/channels, and scaling/crop, persisted by
  stable destination id (`DestinationProfile`, `DestinationProfileCodec`).
  Changing the portrait RTMP profile no longer touches YouTube, and vice
  versa. An upgrading user's existing global setting is migrated into both
  destinations without overwriting an already-stored profile.
- **A genuine encoder plan.** GO LIVE resolves a `LiveOutputPlan`: a single
  destination's profile really drives the encoder (including a real
  `1080x1920` portrait canvas), and the YouTube CDN declaration is taken from
  the YouTube destination's own profile so the declared and encoded renditions
  cannot disagree.
- **Single-row floating live dashboard.** The overlay's stacked text panel is
  replaced by one horizontal pill — app icon, LIVE, title/channel/started,
  preview, separator, then MSGS / WATCHING / VIEWS / TIME and compact controls
  — with a deliberate compact mode for narrow screens that shrinks the row
  instead of wrapping or dropping a statistic.
- **Genuine message count and duration.** `ChatBus` now counts received
  messages outside the 100-message ring (so the figure keeps climbing instead
  of freezing at the cap), and the dashboard's TIME is measured from YouTube's
  authoritative `actualStartTime`, never from the local encoder start.

### Reported limitations
- **Simultaneous destinations with DIFFERENT output profiles is not possible
  in this engine.** RootEncoder 2.8.1 `StreamBase` owns one `VideoEncoder` and
  one GL interface, and `MultiRtmpStream` forwards one encoded buffer to every
  client. Rather than silently sending, say, landscape 1440p to a portrait
  destination, GO LIVE refuses the combination and names both destinations and
  the differing field. Same-profile multi-destination streaming is unchanged.
  See `docs/INDEPENDENT_DESTINATIONS_PLAN.md` for the phased path.
- **The preview thumbnail is an honest placeholder.** MediaProjection renders
  directly into the encoder's input surface, so no bitmap exists to sample
  without adding a second capture surface.

### Verification boundary
- Development CI green (25/25 steps: unit tests, lint, release+debug APK,
  signing verification, packaging attestation). Emulator smoke green (AVD
  boot, install, launch, instrumentation). Those prove compilation, the suite
  and installability — they do **not** prove real YouTube connectivity, and
  they cannot prove S25 Ultra encoder behaviour at 2K60. The physical-device
  acceptance matrix (YouTube-only 1440p60, RTMP-only portrait 1080p60, both,
  dashboard behaviour, external stop) remains **DEVICE TEST REQUIRED**.

## 0.5.26-dev — YouTube Direct declares the real stream profile

### Fixed
- **The API request declared a deprecated field and no frame rate.** `liveStreams.insert` sent `cdn.format` (e.g. `"1080p"`), which YouTube deprecates, carries no frame rate, and accepts any string — so a 1440p60 session and a 1080p30 session were indistinguishable to the API. The request now carries `cdn.resolution` + `cdn.frameRate` + `cdn.ingestionType`, built from the same quality/fps selection the encoder uses. Every selectable profile is now pinned by test to send exactly its own rendition, and a declaration outside the documented tables is refused before any quota is spent.
- **Provisioning never received the session's real quality.** Every session silently declared the default because the call site passed no profile. `MainActivity` now captures the selected quality/fps *before* the provisioning worker starts (so a mid-provisioning change of the picker cannot desynchronize the request from the encoder) and hands it to `DirectProvisioning`, which records it as `Provisioned.declaredProfile`.
- **Stream reuse could silently contradict the declaration.** A stream minted for 1080p30 could be reused for a 1440p60 session, making the API declaration a lie with no error at insert time. Reuse now compares the stream's stored `cdn.resolution`/`cdn.frameRate` with this session's profile. A stream that states no rendition stays reusable — unknown is not contradictory, and replacing it would cost 50 quota units for nothing.
- **An insert that silently kept the monitor stream looked like success.** The response is now validated: a stored `enableMonitorStream: true` cannot go live on ingest with this app's direct `live` transition (it only ever requests `live`, never `testing`), so it is reported as a retryable `ingestConfigRejected` instead of a healthy session that never appears on YouTube. Only an *explicitly stated* monitor stream counts — an absent field stays unknown rather than being invented into a failure.
- **Duplicate chat workers.** `ensureWorker()` started a new thread on every call while an existing loop was still alive, so `start()` + `beginLink()` + a grant left several loops polling at once (duplicate polls, out-of-order state posts, and the `interrupt()` wake-up landing on the wrong thread while older loops slept out their park). Exactly one worker now runs; a live one is woken, and a stopped-but-unwinding one is joined before its replacement.
- **"Connected but still says link your account".** The authorization path decided "no link in progress" from a snapshot taken *before* the blocking silent-authorize call, so a link armed during that window got a bogus ERROR followed by a long park. The arming flags are re-read after the call, and an armed link gets the short wake-up.

### Verification boundary
- Mocks no longer answer success to everything: the stream endpoint rejects the deprecated `cdn.format` and an incomplete `cdn` block (`400 invalidParameter`) and records the declared rendition, and broadcast transitions follow the real rules (terminal complete/revoked, monitor stream gating `live`, going live activating the ingest stream).
- Development CI: unit tests + lint + release/debug APK + signing verification + packaging attestation all green. Emulator smoke: AVD boot, install, launch and instrumentation green. These prove the code compiles, the suite executes and the APK installs — they do **not** prove real YouTube connectivity, and they cannot prove S25 Ultra hardware encoder capability (that remains a device test).

## 0.5.26-dev — YouTube sign-in now actually connects the account

### Fixed
- **Sign-in never read as connected.** The Accounts card derived `CONNECTED` from *authorization + a LIVE chat feed*. A linked account with no broadcast yet parks at "waiting for your broadcast", so the card sat on CONNECTING/AUTH REQUIRED forever — the exact "logged in but YouTube is not connected" symptom. For YouTube a recorded grant is now the link (chat feed state stays a chat nuance); Twitch keeps its connection-driven mapping.
- **GO LIVE trapped in a re-link loop.** `startProvisioning` asked for a grant while the YouTube provider was disabled: `interactiveGrant()` recorded the token, but `reviveIfEnabled()` skips disabled providers, so nothing ever started a worker. GO LIVE now enables the provider before opening the sign-in UI, and a one-shot resume finishes the GO LIVE it started (20 s bounded wait for the executor-delivered grant, denial/failure surfacing the real reason). Manual GO LIVE clears a stale wait.
- **GO LIVE button stayed disabled after a successful sign-in.** `canGoLive`/`goLiveBlockReason` were computed only when some unrelated state changed. They are now re-derived on a 1.5 s tick while the activity is shown.
- **A valid sign-in still produced no broadcast (auto-start trap).** New broadcasts were inserted without `contentDetails`, so YouTube defaulted `enableMonitorStream=true`/`enableAutoStart=false` and refused to go live on ingest without a manual transition. Insert now sends go-live-now `contentDetails` (`enableAutoStart:true`, `recordFromStart:true`, `monitorStream.enableMonitorStream:false`); auto-stop is left OFF so the app ends the broadcast explicitly. Reuse rejects a broadcast that cannot be started.
- **Boolean fields were decoded as null.** `parseBool` read booleans through a string accessor, but JSON `true`/`false` parse as non-string values, so `autoStart`/`monitorStreamEnabled` always fell back to the defaults and every reusable broadcast looked unstartable. Now decoded through the typed accessor.
- **"No YouTube channel" was reported as a login problem.** Google accounts without a channel answer `youtubeSignupRequired`/`channelNotFound`; the app asked the user to sign in again (which changes nothing) and hot-looped. It now halts with the real reason and surfaces NO CHANNEL with a "create channel" action on Accounts, the Stream destination card, the chat panel, the overlay, and the GO LIVE block reason.
- **Disconnect did not stick.** `unlink()` only dropped the cached token; Play services silently re-minted the same grant on the next start, so the account reconnected itself seconds later. Disconnect now revokes the grant (`oauth2.googleapis.com/revoke`, with the GMS cache-clear fallback), remembers the newest token from every grant path, suppresses silent re-auth until the user links again, and wakes the worker so the disconnect is visible immediately.
- **A permanent API error spun "reconnecting" forever.** Permanent 4xx responses (disabled API, insufficient permissions, invalid request) now halt with the exact reason instead of hot-looping, and a halted worker revives through the normal start path.
- **Failed sign-ins were undiagnosable.** The status line now always carries the machine-readable YouTube reason in brackets; the OAuth registration identity (package + signing SHA-1) is breadcrumbed before every sign-in and named in the "error 10" message, so an unregistered Android OAuth client is fixable from the phone.

### Verification boundary
- JVM harness: 1544/1544 (1543 baseline + new), no existing test weakened. New `YouTubeChannelConnectTest` covers the no-channel mapping, permanent-4xx halt and revive, disconnect-suppress-and-revoke, and reason visibility. Gradle/APK builds still unavailable in this sandbox; device verification on Galaxy S25 Ultra still required.
- Google Cloud Console action still required by the app owner: register the Android OAuth client for package `com.jubersaleem.mobilegamingstreamer` (and `.debug`) with SHA-1 `FB:37:E9:28:27:B4:00:E5:32:40:DE:76:DE:0B:67:78:8B:3E:CD:49`.

## 0.5.26-dev — Multi-destination GO LIVE gate + custom RTMP account management

### Added
- Accounts & Integrations: Custom RTMP destinations section with add/edit/delete, encrypted-on-device stream-key storage (vault slots), ready/needs-setup status, and GO LIVE selection toggles.
- Behavioral JVM regression tests: `SessionLifecycleBehaviorTest` (StartupSessionGate/StopPendingLatch/output isolation) and `QuotaAccountingBehaviorTest` (quota settlement/refund behavior).

### Changed
- GO LIVE gating/handoff now uses persisted `LiveSelection` over YouTube + custom RTMP destinations, with legacy `StreamDestination` fallback/sync for backward compatibility.
- `startBroadcastFlow` validates selected multi-destination set via `LiveSelectionPolicy.blockReason` and keeps legacy default manual server/key flow compatible.

### Verification boundary
- `python3 scripts/check_duplicate_imports.py` and `python3 scripts/verify_release_readiness.py` passed locally in this sandbox.
- JDK/Gradle/Android SDK not available in this sandbox: unit tests, lint, debug/release APK builds, CI, and emulator/device verification were **NOT RUN** here.
- No GitHub release/tag/PR created. Physical-device verification on Galaxy S25 Ultra still required.

## Unreleased — Phase M streaming quality (M2–M8, not device-verified)

### Added
- M2 pre-flight encoder gating: background `MediaCodecList` probe (hardware AVC + surface input + `areSizeAndRateSupported`) dims unsupported resolution/FPS options before streaming; fail-open; 1440p ceiling preserved; prepare-and-fallback ladder unchanged as the mandatory backstop.
- M3 bitrate safety: per-profile min/default/max ranges, prepare-time and on-the-fly clamping (service is the authority; overlay presets unchanged), per-profile guidance, and a manual step-down suggestion under network pressure. No automatic switching, no ABR claim.
- M4 encoder configuration: I-frame interval 1–4s (2s default), verified against RootEncoder 2.8.1 sources; H.264 profile/level deliberately stay at the library default (documented); hardware encoding mandatory; encoder init failure keeps "Try 720p30" guidance; profile fallbacks are now messaged in status and recorded in diagnostics.
- M6 streaming telemetry: measured sender drops (labeled as network backpressure — encoder-side drops don't exist in the library and are never shown), encoder/sender/network progress flags, and a recommendation-only surface-recreation hint in the workspace health card. No automatic recovery trigger; capture reauthorization untouched.
- M7 workspace: extended video-profile card (gated resolution/FPS, manual bitrate selector, I-frame selector, live health card). No redesign; accounts, chat, scenes, overlays, and floating controls untouched.

### Verification boundary
- M5 HDR documented no-go: SDR only, nothing advertised.
- JVM harness: 1239/1239 (1200 baseline + 39 new), no existing test weakened; release-readiness audit and duplicate-import check pass. CI NOT RUN (no authorization — no push yet). Two-hour stream, per-profile matrix, thermal, and A/V sync require USER physical-device testing.

## Unreleased — Accounts & Integrations hub

### Added
- New Settings → Accounts & Integrations page (`ACCOUNTS` route, system-back returns to Settings, restorable across process death): one card per live platform plus a non-functional Coming Soon section.
- YouTube card reuses the existing Play-services `AuthorizationClient` flow (account picker + consent via `YouTubeAuthActivity`, silent renewal, in-memory tokens only): connect, disconnect, reconnect/authorization-required and error/retry states, and the API quota note. No duplicate OAuth flow, token store, or provider instance.
- Twitch card preserves the device-code flow: connection status, Client ID field with dev-console instructions (`dev.twitch.tv/console` → Applications → Register Your Application; no secret needed), verification URL + user code, disconnect/unlink, retry and authorization-required states.
- Coming Soon cards for Kick and Facebook Live, researched against the official docs (`docs/INTEGRATIONS.md`): no buttons, cannot start OAuth. TikTok LIVE and Rumble evaluated and rejected (no public official chat API).
- Pure account-link status/action model (`studio/accounts/AccountLinkState.kt`): Not connected / Connecting / Connected / Reconnecting / Authorization required / Configuration required / Connection error; Connected only after actual provider authorization.
- 24 hub tests (status mapping, connect plans, catalog pins, shared-provider delegation, navigation/secrets/Coming-Soon structure).

### Fixed
- L-H3: rewrote the stale video-ID/WebView chat copy in the in-app Privacy Policy, `docs/privacy-policy.html`, and README to describe the real Google-authorization and Twitch device-code flows.
- L-H4: the overlay's client-ID hint now points at the real destination (Settings → Accounts & Integrations).

### Verification boundary
- JVM harness: 1200/1200 (1176 baseline + 24 new), no existing test weakened. Android compilation, unit tests, lint, APK and emulator install verified via GitHub Actions CI on this branch. Physical-device OAuth and live chat round-trips still USER TEST REQUIRED.

## 0.5.25-dev — Build repair: Studio actions wiring + Play-services token invalidation

### Fixed
- Restore `:app:compileDebugKotlin`: add the missing `onAddViewersLayer`/`onAddStatusLayer` actions to `StudioActions` (with the convention's no-op defaults) and forward them through `SceneEditorScreen` to `LayerManagerSheet`, matching the `MainActivity` call site. Viewers and status scene layers are preserved; no call-site behaviour changes.
- Replace the non-existent `AuthorizationClient.clearToken`/`ClearTokenRequest` API with `GoogleAuthUtil.clearToken` for YouTube token-cache invalidation in `PlayServicesYouTubeTokens.dropCached`. Silent authorization, hourly renewal, unlink and reauthorization flows are unchanged; play-services-auth stays at 20.7.0.
- Fix `VaultChatTokenStore.load` using `return` inside an expression-body function (block body, same semantics).

### Verification boundary
- JVM harness: 1176/1176, no existing test weakened. Android compilation, unit tests, lint, APK packaging/signing and emulator install verified via GitHub Actions CI on this branch. Physical-device testing on the Galaxy S25 Ultra still required.

## 0.5.24-dev — Throwable-total capture reauthorization (RTMP survives restart)

### Fixed
- Harden the capture-reauthorization path so an unexpected throw (even an `Error` from device-specific framework or library behaviour) during capture attach can never crash the process that carries the live RTMP broadcast. The attach sequence is now Throwable-total: tracked just-built resources plus an outer boundary funnel every throw through the just-built-resources cleanup, with a last-resort net around the cleanup itself.
- Isolate both projection-death callbacks (initial start and reauth attach) and the status-notification publish against unexpected throws, so capture interruption, attach, denial, and timeout handling degrade to log lines instead of process death.
- Add 12 reauthorization-isolation regression tests (`StreamReauthIsolationTest`): attach totality, just-built-resource tracking, both crash-isolated `onStop` sites, notification-fault isolation, multi-episode torture walk, shared consent site, and destruction-during-interruption reset.

### Verification boundary
- JVM harness: 989/989 (977 baseline + 12 new), no existing test weakened. Device/CI verification still required: Gradle compile, unit tests, lint, release APK, emulator install/launch/lifecycle, and the on-device RTMP regression matrix on the Galaxy S25 Ultra.

## 0.5.23-dev — Safe speaker mute, tuned voice chain, premium clay system

### Fixed
- Rebuild the floating-panel local speaker mute on an ownership policy: the previous music volume is recorded, restored exactly once on unmute or overlay destroy, hardware-button changes always win, only the music stream is touched, and failures are logged instead of swallowed. The stream mix is never affected.
- Stop a live screen-capture projection defensively when the capture-test service is destroyed.
- Make platform echo-cancellation/noise-suppression attach idempotent, log unavailable or failed effects, and skip them explicitly on the BGMI speaker route so acoustic teammate voice is preserved.
- Correct the Tools page RTMP row to report STREAMING while live instead of a stuck CONNECTING label.
- Centralise broadcast-status interpretation so the app, overlay and Studio page agree on standby/starting/live/error, and give the Studio hero and top bar a truthful error state.

### Added
- Add a capture-diagnostics well on the Audio page reporting the running session's microphone source, external input, stream-audio mute and capture state.
- Add a session footer to the floating panel repeating the stream-audio toggle and microphone route.
- Add a single clay design-token contract (`docs/DESIGN_TOKENS.md`): one palette, explicit semantic colors, depth presets and overlay fills; no screen scatters its own brand colors.
- Add TalkBack support: control roles and labels, page-title headings, one announcement per broadcast transition, and content descriptions on every overlay control.
- Add JVM unit tests for the speaker-mute policy, status classification, announcements and the audio-source fallback matrix.

### Changed
- Retune the studio voice chain conservatively: gentler noise gate that preserves quiet speech, slower asymmetric auto-gain, softer compression and a subtler presence lift.
- Retune status tones: teal live, green healthy, graphite standby, violet information, new amber warnings for degraded-but-working states, red reserved for errors and destructive ends.
- Rebuild the floating panel as dark graphite glass with mono status and IDs, 48dp controls and token-matched action colors.
- Synchronise the in-app version label with the Gradle version through one constant enforced by the release-readiness audit.

### Verification boundary
- CI verifies compilation, unit tests, lint, APK packaging and the pinned signing certificate. Voice-chain tuning, AEC/NS behaviour, BGMI routing, speaker-restore flow and TalkBack announcements still require testing on the Galaxy S25 Ultra.
- Android playback capture remains subject to the game's playback usage and capture policy. Accessibility microphone sharing does not grant unrestricted access to protected playback streams.

## 0.5.22-dev — Glip-style concurrent microphone capture

### Added
- Add an explicit, user-enabled Android Accessibility Service for the concurrent microphone-capture path used by Glip/RootEncoder.
- The service does not retrieve window content, inspect screen text, perform gestures or automate other apps; it listens only for window-state events required by the accessibility-service declaration.
- Route microphone recording through a manager created by the connected accessibility-service path.
- Select Android microphone sources using the observed Glip pattern: DEFAULT with the accessibility bridge and built-in microphone, VOICE_RECOGNITION with an external headset, and MIC as the fallback when the bridge is disabled.
- Keep AEC/NS from suppressing acoustically captured phone-speaker voice on the built-in speaker route; the existing high-pass filter and independent internal-playback mixer remain active.
- Add an in-app setup control that opens Android Accessibility settings and reports whether the bridge is enabled.
- Add unit tests for all three microphone-source selection cases.
- Add an on-device studio voice chain for the microphone path: noise gate with hysteresis, slow automatic gain, soft-knee compressor and presence EQ on top of the existing high-pass filter and platform AEC/NS.
- Report live echo-cancellation, noise-suppression and voice-optimizer state from the broadcast service to a new Voice Optimization card on the Audio page.
- Add JVM unit tests for every voice-chain stage: gate open/close/release, AGC boost/freeze/unity, compressor curve, presence EQ response, full-chain level and stereo handling.

### Changed
- Redesign every page, menu, dialog, card, input, button and navigation surface with the full claymorphism pattern: raised clay cards with soft opposing shadows, recessed wells for fields and selectors, and tactile pressed/selected states.
- Apply one clay-only appearance across Studio, Stream, Audio, Tools, Settings, About, Legal and the floating-control overlay; the legacy Classic skin and theme switcher are removed.
- Separate Compose rendering (`StudioShell`, `StudioUiState`, `StudioActions`) from the activity's streaming, permission, overlay and key-persistence behaviour; no streaming, audio, permission or persistence behaviour changes.

### Verification boundary
- CI verifies compilation, tests, lint and APK packaging. Actual concurrent BGMI voice-chat capture, speaker audio pickup, echo behaviour and YouTube audio output still require testing on the Galaxy S25 Ultra.
- Android playback capture remains subject to the game's playback usage and capture policy. Accessibility microphone sharing does not grant unrestricted access to protected playback streams.

## 0.5.21-dev — APK installation and signing continuity

### Fixed
- Pin one development signing identity in the repository, explicitly configure Android Gradle Plugin to sign debug APKs with it, and use that certificate for every pull-request, branch-push and manually dispatched APK.
- Verify the APK certificate fingerprint against the pinned keystore before packaging or publishing.
- Keep the requested 60 FPS across lower-resolution hardware fallbacks before dropping to 30 FPS, and cover fallback ordering/orientation with unit tests.
- Remove event-scoped Actions cache signing-key drift from the distributable build path.
- Because the historical 0.5.19 and 0.5.20 APKs were already signed with different certificates, users upgrading from either historical build may need one uninstall/reinstall to move onto the pinned identity.

### Verification
- CI checks the APK signature and exact certificate fingerprint. Device installation still needs confirmation on the Galaxy S25 Ultra.

## 0.5.20-dev — Video frame pacing and capture smoothness

### Fixed
- Pace OpenGL screen-capture frames to the selected H.264 encoder FPS instead of allowing the display refresh rate to feed the encoder unchecked.
- Match MediaProjection forced-render fallback cadence to the active 30/60 FPS profile rather than a fixed 15 FPS.
- Preserve the existing hardware H.264 profile fallback, RTMP transport, audio sources and stream lifecycle.

### Verification boundary
- CI verifies compilation, unit tests and lint; sustained 30/60 FPS, frame pacing and thermal performance still require live testing on the Galaxy S25 Ultra.

## 0.5.19-dev — Audio capture lifecycle hardening

### Fixed
- Release both AudioRecord instances safely when stream preparation fails before recorder threads start.
- Attach AEC/NS explicitly to the microphone AudioRecord session and release those effects during stop; playback capture never receives microphone effects.
- Keep the audio-source cleanup path safe for partial startup and repeated stop/release calls.

### Verification
- Re-run JVM DSP/mixer tests, Android lint and APK compilation in CI.
- Device validation of actual BGMI voice routing, echo cancellation, noise suppression, audio route changes and long sessions remains required.

## 0.5.18-dev — Microphone DSP and isolated game-audio mixing

### Added
- Capture microphone and eligible Android playback using independent AudioRecord sessions.
- Attach Android platform Acoustic Echo Cancellation and Noise Suppression to the microphone session only; game playback bypasses voice processing.
- Add an 80 Hz microphone high-pass filter for handling noise, low-frequency rumble and wind/plosive energy.
- Add PCM mixing with peak headroom protection and move stream audio input to 48 kHz.
- Add JVM tests for high-pass response, speech-band preservation, mixer headroom and microphone continuity when playback frames are absent.

### Audio capture limits
- Microphone and captured game playback are processed independently, then combined into one AAC stream track; viewers do not receive separate selectable tracks.
- Teammate voice is included only when the game routes it through Android playback usages allowed by AudioPlaybackCapture. Apps can opt out, and voice-communication usage is not generally capturable.
- Platform AEC/NS effectiveness depends on device, audio route and vendor implementation. The high-pass filter is not adaptive noise cancellation. AGC is not enabled by default because it can raise background noise between speech phrases.

### Verification boundary
- CI covers JVM DSP/mixer tests, Android lint and APK compilation.
- Actual BGMI teammate-voice routing, speaker echo reduction, headset/Bluetooth routing, microphone quality and long-session stability require Galaxy S25 Ultra testing.

## 0.5.17-dev — Phase 3 studio polish and Phase 4 release-readiness checks

### Phase 3 — Studio experience
- Animate broadcast status transitions and the broadcast workspace's content-size changes.
- Apply the selected Claymorphism or Classic theme to the floating control panel surface and state controls.
- Preserve the floating bubble, drag-to-dismiss, bitrate presets, local speaker mute, stream-audio mute, YouTube chat and explicit stop/cancel actions.

### Phase 4 — Release-readiness engineering
- Extract RTMP/RTMPS destination validation into a pure JVM helper and add positive/negative unit tests.
- Run JVM unit tests and Android lint in CI before packaging the debug APK.
- Add a CI source audit for manifest permissions/service declarations, privacy disclosures, and version/changelog consistency.
- Correct the privacy policy: opt-in stream-key persistence is AES-GCM encrypted with an Android Keystore key; no AccessibilityService is declared in this build.
- Add a practical pre-release/closed-beta checklist.

### Verification boundary
- CI can verify compilation, unit tests, lint and source-level declarations.
- Galaxy S25 Ultra tests are still required for Clay/Classic rendering, overlay touch/layout, RTMP delivery, microphone/game audio, echo/noise suppression, rotation, thermal behaviour and long-session stability.
- This is a development APK, not a Play Store release approval or signed production build.

## 0.5.16-dev — Phase 2 live stream health watchdog

### Added
- Monitor outgoing bitrate after the first successful live confirmation.
- Detect a live output stall lasting 20 seconds and stop the stalled session with a clear retry instruction.
- Require a fresh user-approved MediaProjection session for a retry; never silently reuse an Android projection token.
- Guard disconnect callbacks during intentional stop so a late callback cannot overwrite the user's final stop reason.

### Verified in code
- Ordered hardware H.264 preparation fallback across requested and lower supported profiles.
- Outgoing FPS and bitrate telemetry; FPS is not represented as a dropped-frame count.
- Explicit retry guidance for RTMP connection/authentication failures.

### Physical validation still required
- Rotation, selected-app resizing, sustained FPS, thermal behaviour, real network-loss recovery and long-session stability on Galaxy S25 Ultra.
- Android 14+ MediaProjection token restrictions prevent safe automatic recreation of the capture VirtualDisplay from a previously used token.

## 0.5.15-dev — Phase 3 secure RTMP destination and key handling

### Fixed
- Add optional encrypted stream-key persistence using an AES-256-GCM key held by Android Keystore.
- Keep only the encrypted payload in app-private preferences; plaintext is never written to preferences or logs.
- Add a visible opt-in control to remember the key securely on this device, with a clear opt-out that deletes the stored ciphertext.
- Restore a remembered key after app relaunch when enabled.

### Preserved
- RTMP/RTMPS URL and non-empty key validation before capture permission and service startup.
- Masked stream-key entry, YouTube RTMP destination default, H.264 profile fallback and connection/authentication status.
- Failed RTMP connections end the current capture session with a clear message; retry requires the user to start GO LIVE again and grant a fresh Android capture session.

### Security and validation
- Stream keys are sent only to the RTMP/RTMPS destination configured by the user.
- Prefer RTMPS where the provider supports it; plain RTMP does not encrypt transport traffic.
- CI build and encryption/decryption code-path tests required; device validation remains pending.

## 0.5.14-dev — Phase 2 encoder fallback and stream health

### Added
- Ordered hardware H.264 profile fallback when the requested resolution/FPS cannot be prepared.
- Fallback ladder preserves the requested profile first, then tries lower FPS and/or lower resolution.
- Live output FPS telemetry alongside the selected encoder profile and outgoing bitrate.
- Clear retry guidance after RTMP connection failure or disconnection.

### Important platform constraint
- Automatic reconnection is not attempted with a previously used MediaProjection token. Android 14+ limits a projection session to one VirtualDisplay creation; a fresh user-approved capture session is required for a safe new attempt.

### Still requires physical-device validation
- 720p/1080p/1440p at 30/60 FPS on the Galaxy S25 Ultra.
- Selected-app capture resizing, rotation, sustained FPS, thermal behaviour and actual network recovery.
- The FPS counter measures outgoing frames; it is not a dropped-frame counter.

## 0.5.13-dev — Phase 1 reliability and audio correctness

### Fixed
- Removed the mandatory Accessibility-service gate because the existing service did not perform microphone or compatibility work.
- GAME-only playback capture no longer starts the microphone foreground-service type; Android still requires RECORD_AUDIO permission for AudioPlaybackCapture.
- Stream-audio mute now covers InternalAudioSource as well as microphone and mixed audio sources.
- Restored broadcast state is validated against a live service heartbeat to avoid showing stale LIVE status after unexpected process termination.
- Floating controls use the same heartbeat validation when restoring broadcast state.

### Preserved
- MIC, GAME, NORMAL and BALANCED audio modes.
- Stream-key validation and per-session MediaProjection consent.
- Floating bubble, bitrate controls, local speaker control and explicit Stop Broadcast action.
- Existing Classic and Claymorphism themes.

### Verification
- CI debug build required before installation.
- Physical-device checks still required for microphone echo, AEC/NS effectiveness, game audio capture and long-session stability.

## 0.5.12-dev — Claymorphism studio redesign

### Added
- Reworked the Claymorphism palette into a warm lavender, cream, coral and mint visual system.
- Added a richer streaming-studio hero with clear on-air, connecting, capture and standby states.
- Added sculpted destination fields and segmented video/audio profile controls.
- Refined header hierarchy, spacing, card depth and tactile selection states.

### Preserved
- Classic theme remains available.
- Existing RTMP validation, stream-key prompt, screen-capture consent and audio-mode choices remain in place.
- Floating controls, notification controls and explicit End Broadcast behaviour are unchanged.

### Validation
- Android CI build is required before this development APK is considered installable.
- Clay rendering and touch interaction still require testing on the Galaxy S25 Ultra.
- Visual changes do not imply that audio echo cancellation or game-audio capture has been device-verified.

## 0.5.11-dev — Microphone input routing and stream audio controls

### Fixed
- Use Android's DEFAULT microphone source so the platform echo-cancellation and noise-suppression effects can attach where supported, instead of switching to VOICE_RECOGNITION when a headset is connected.
- Select a connected wired, USB or Bluetooth headset microphone as the preferred input device when Android exposes one.
- Keep microphone processing separate from input-device selection; headset detection no longer changes the Android audio source mode.

### Added
- Add a dedicated floating control to mute/unmute the stream's microphone-containing audio source.
- Keep the existing local speaker-volume control separate from the new stream-audio mute control.
- Preserve the floating bubble, stream lifecycle and explicit End Stream controls.

### Important behaviour
- The stream-audio mute control applies to microphone-only and mixed microphone/game audio sources. It is not a master mute for internal-game-audio-only mode.
- Echo cancellation and noise suppression are requests to Android's audio effects; actual effectiveness depends on the device, route and microphone/speaker acoustics.

### Validation
- CI compilation is required for this version.
- Galaxy S25 Ultra tests are still required for speaker echo, microphone quality, BGMI game audio, teammate voice chat and long-session stability.

## 0.5.10-dev — Required stream-key prompt and complete Claymorphism surface system

### Fixed
- GO LIVE validates the RTMP server URL and stream key before requesting microphone/screen-capture permissions or starting any foreground service.
- An empty stream key opens a blocking dialog with a masked key field. Saving a non-empty key continues the normal GO LIVE flow.
- Whitespace-only keys are rejected; the URL is trimmed and must contain a valid RTMP/RTMPS scheme and host.
- The stream key is not included in validation/status messages.

### UI
- Replaced flat Material cards across the main, settings and about screens with a shared raised-surface component.
- Clay mode uses opposing soft drop shadows, layered gradients, sculpted rims, recessed input fields and raised buttons with pressed-state elevation.
- Kept Classic dark mode styling separate from Clay mode.
- Centralised Clay surfaces and shadows in the shared theme instead of repeating unrelated gradients on individual screens.

### Validation
- CI compilation and Galaxy S25 Ultra device testing are required before treating the UI or validation flow as verified.

## 0.5.9-dev — Keep broadcast running when app task is dismissed

### Fixed
- Removed the RTMP service behaviour that stopped a live broadcast when the app Activity task was swiped from Recents.
- Removed the floating-controls service behaviour that sent a stop request when the app task was removed.
- Closing/minimizing the app or switching away from a selected app is no longer treated as an End Stream command. The foreground RTMP service remains responsible for the active broadcast.
- Explicit Stop actions in the app, floating panel and persistent broadcast notification continue to end the stream.

### Platform limits
- Android can still terminate MediaProjection if the user stops screen sharing from system controls, revokes capture permission, force-stops the package in Android Settings, or the OS kills the app process. No app can guarantee a projection survives an actual force-stop or system revocation.
- If only one app is being captured and it is temporarily not foregrounded, the broadcast service does not intentionally stop; Android may show a blank/paused capture surface depending on the OS and target app state.

### Device validation required
- Verify that swiping Mobile Gaming Streamer from Recents does not stop RTMP, reopening the app restores the current stream state, and only explicit Stop actions end the stream.
- Verify single-app capture behaviour on the Galaxy S25 Ultra.

## 0.5.8-dev — Floating controls restoration hotfix

### Fixed
- Restore the floating bubble immediately after the user approves screen/app capture and GO LIVE starts, rather than waiting for the first outgoing bitrate.
- Explicit GO LIVE and the manual SHOW FLOATING CONTROLS action clear the previous drag-to-dismiss preference, so a previously hidden bubble cannot silently prevent testing or monitoring a new stream.
- Preserve drag-to-close, panel minimize and the existing overlay service implementation.

### Device validation still required
- Verify the bubble appears immediately after screen-capture approval, remains available during Preparing/Connecting/Error, and can be dragged to the close target.
- Verify stream state, RTMP connection and all audio sources on the Galaxy S25 Ultra; CI compilation alone cannot validate device behaviour.

# MobileGamingStreamer — Changelog

Development prerelease builds for device testing.

## 0.5.7-dev — RTMP startup lifecycle and original claymorphism

### Fixed
- Split the RTMP broadcast engine into a dedicated foreground service and the separate user-enabled microphone compatibility AccessibilityService.
- Start the RTMP foreground service directly from the successful Android screen/app capture consent result instead of relying on a broadcast receiver hosted by an AccessibilityService.
- Removed the stop-time call that disabled the AccessibilityService, preventing the next stream start from targeting an unavailable receiver.
- Keep the accessibility service free of active event subscriptions and without window-content retrieval.

### Updated
- Restored a more pronounced claymorphism visual language: warm layered surface gradients, deeper soft shadows, larger sculpted corners and rounded control geometry.
- Updated in-app and HTML privacy wording to describe the no-event-subscription accessibility implementation.
- Bumped development build to 0.5.7 (versionCode 14).

### Device validation still required
- GitHub Actions compilation does not prove RTMP connection, capture of a selected app window, or BGMI microphone/game/teammate audio on the Galaxy S25 Ultra.
- The AccessibilityService declaration remains in the APK. Play Protect's sideload block cannot be bypassed by changing the install UI; Google review/appeal or compliant Play distribution is required.

## 0.5.6-dev — About, settings, Claymorphism theme and Play readiness

### Added
- Added About page crediting Juber Saleem as developer and BGMI / PUBG Mobile streamer.
- Added Settings navigation with persistent Classic and Claymorphism theme choices.
- Added a shared theme palette and original claymorphism surfaces with pronounced rounded forms, raised highlights and deeper 3D shadows and a warm light palette.
- Added in-app Privacy Policy and Terms & Conditions pages.
- Added standalone HTML legal pages under docs/ for future GitHub Pages hosting.
- Added explicit affirmative Accessibility disclosure before launching Android Accessibility settings.
- Added a Play Store readiness audit covering AccessibilityService, foreground-service declarations, privacy hosting, Data safety, store listing, signing and test requirements.
- Updated version to 0.5.6 (versionCode 13) and corrected APK artifact/release filename mismatches.

### Review notes
- targetSdk and compileSdk are API 36.
- The AccessibilityService is not declared as an accessibility tool. It has no active event subscriptions and has canRetrieveWindowContent=false; its Play Console declaration and review video are still required.
- The debug APK is for device testing only. A signed release Android App Bundle and protected upload key are still required for Google Play.
- The legal HTML files are not publicly hosted until GitHub Pages is enabled and verified.
- Google Play approval, BGMI audio capture, teammate voice capture, and long-session stability are not certified by this source update.

## 0.5.4-dev

- Replaced the microphone-only RtmpDisplay audio setup with RootEncoder GenericStream + ScreenSource.
- Added selectable microphone-only, internal game/device playback-only, and microphone + game audio modes.
- Default audio mode is BALANCED. Mixed mode uses MediaProjection AudioPlaybackCapture and separate microphone/internal volume levels.
- Enabled platform echo cancellation and noise suppression for microphone and mixed capture paths; game-only mode avoids applying voice processing to game playback.
- Fixed portrait output dimensions to standard 9:16 canvases at 720x1280, 1080x1920 and 1440x2560. Landscape output uses standard 16:9.
- Portrait mode now uses a centered 16:9 gameplay viewport, leaving black upper/lower bands reserved for custom graphics and templates.
- Added stream resource release on stop/disconnect to avoid stale projection/audio capture sessions.
- Android playback capture is subject to the target game's capture policy; some games may prohibit it. Device testing is required to confirm BGMI audio.

## 0.5.3-dev

- Unified the app and floating-control stop actions through the RTMP service stop entry point.
- Floating controls now listen for RTMP state changes and close when the broadcast stops or fails.
- Added resolution/frame-rate-aware starting bitrate profiles: 720p (4/6 Mbps), 1080p (8/12 Mbps), and 1440p (14/18 Mbps).
- Expanded live bitrate adjustment up to 18 Mbps.
- These changes require physical-device testing; they do not yet prove microphone or internal game-audio capture.

# MobileGamingStreamer — Changelog

Development prerelease builds for device testing.

## 0.5.1-dev — Stream startup and floating bubble fixes

### Fixed
- Initialize the microphone/AAC audio encoder before starting RTMP. RootEncoder has a documented screen-only capture issue where video frames can stall when no audio source is initialized.
- Request microphone permission before starting a live session and declare the microphone foreground-service type.
- Request Android Display over other apps permission before live capture so the recorder-style floating bubble can appear automatically after the user approves screen capture.
- Use a compatible AAC encoder selection rather than forcing the audio encoder to hardware-only.

### Added
- Compact draggable app-icon bubble appears after the user approves screen capture.
- Bubble dims after 3.5 seconds and expands to controls only when tapped.
- Floating overlay windows use Android FLAG_SECURE so their contents are excluded from normal screenshots and screen capture.
- Expanded controls retain stop-stream and live bitrate presets.
- Main status now identifies screen video plus microphone audio.

### Platform notes
- Android still requires explicit screen-capture consent for every new MediaProjection session. The app cannot silently start capturing Chrome or BGMI without the system confirmation.
- The YouTube video ID is not transmitted in RTMP server URLs or stream keys. Automatic chat discovery requires YouTube account OAuth and the YouTube Live Streaming API; a manual ID is retained until that integration is configured.
- Microphone capture is implemented. Internal game playback audio and mixing with microphone are still a separate milestone; Android may restrict capture for some apps.
- The overlay is marked secure to keep its UI out of captured video. Verify this on the target Samsung device, as OEM capture behaviour can vary.

## 0.5.2-dev — RTMP pipeline and GO LIVE flow corrections

### Fixed
- Correct the audio codec policy: keep hardware H.264 for screen video but select the first compatible AAC encoder instead of forcing hardware audio encoding. The earlier 0.5.1 changelog described this intended policy, but the service implementation had not actually applied it.
- Keep the session in a connecting state until RootEncoder reports a positive outgoing bitrate. Connecting or encoder-ready callbacks no longer mark the broadcast LIVE.
- Add a 25-second startup watchdog. If no outgoing bitrate is detected, stop the failed session and publish a visible failure reason instead of leaving a false live state.
- Use a steady 15 FPS force-render setting for MediaProjection so static screens continue producing video frames.
- Calculate the requested output from physical display metrics rather than the launcher activity's window bounds. This avoids choosing portrait dimensions merely because the user launched GO LIVE from the portrait dashboard before selecting a landscape game.

### Changed
- Make **GO LIVE • SELECT APP** the first screen and the single broadcast entry point. After the user taps it, the app requests Android screen-sharing consent; the user selects BGMI or another app in the system picker.
- Make overlay permission optional for streaming. The floating bubble is started only after outgoing video bitrate is confirmed, and only if overlay permission is granted.
- Fix the return-from-Settings flow for enabling floating controls so it no longer accidentally launches a new screen-capture session.
- Update README to describe implemented functionality and remaining device-validation work accurately.

### Validation status
- GitHub Actions compilation is required for this commit.
- Actual RTMP delivery, Samsung MediaProjection app-window capture, overlay exclusion, and microphone capture still require physical-device testing. A successful APK build is not a streaming certification.
