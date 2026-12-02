# Stream screen: one place to go live

The streaming UI was simplified so that going live takes one screen. The
Glip-style flow is used as the reference: pick the platforms, check the
title, tap GO LIVE.

## Screens

| Where | What it does |
| --- | --- |
| **Stream** tab (`StreamControlCentrePage`) | Status and GO LIVE / STOP. "Where to stream": one row per destination with a toggle. Add, edit, and delete RTMP destinations in one dialog. Title and scene with one EDIT link. One link to quality and encoder settings. |
| **Accounts & Integrations** (`AccountsPage`) | YouTube and Twitch sign-in for chat, and the YouTube dual-stream vertical feed. It no longer lists RTMP destinations. |
| **Quality & encoder** (`StreamWorkspacePage`) | Streaming mode, video profile, per-destination profile editor, audio source, transport. It no longer has a destination picker or a Manual RTMP form. |
| **Broadcast Manager** | Title, description, privacy, and presets for the YouTube broadcast. This is the only place to edit them. |

## Removed duplicates

- **Output Layout** page: its toggles moved to the Stream tab, and its streaming-mode selector moved to Quality & encoder.
- **Settings destinations card** (a second copy of the YouTube and RTMP toggles).
- **Accounts Custom RTMP list** and its add or edit dialog. Both now live on the Stream tab.
- **Advanced destination picker** and **Manual RTMP setup** form, which repeated the Stream tab.
- **Direct title and privacy** controls on the Advanced page. These duplicated the Broadcast Manager.
- **Pre-flight readiness** and **destination summary** cards on the Stream tab. The GO LIVE block reason is still shown under the status.

## Behaviour that did not change

- GO LIVE is gated by the same `canGoLive` / `goLiveBlockReason` checks.
- RTMP keys are written only to the encrypted vault and are never shown again. A blank key on edit keeps the saved key.
- A destination that is not ready (invalid server URL, missing key) can still be switched off, but cannot be switched on.
- YouTube is connected from Accounts. Its row on the Stream tab opens Accounts when not connected.

## Verification

Source-level checks only, in `StreamScreenStructureTest` and the updated
structure tests. These confirm the wiring and the removals. They do not
prove that the screens render or stream. Device and YouTube receiver checks
are not done.
