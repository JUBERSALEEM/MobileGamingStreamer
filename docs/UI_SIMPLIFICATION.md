# UI simplification: three dock pages

Status: implemented (mockups approved by the user, `docs/mockups/1–3`).
This documents what changed and the compatibility contract that keeps every
existing function reachable.

## The dock

| Before (4 items) | After (3 items) | Page token(s) |
|---|---|---|
| Stream | **Live** | `STREAM` |
| Scenes + Audio (two items) | **Studio** | `SCENES`, `AUDIO` (segmented) |
| Settings | **Settings** | `SETTINGS` |

- The **Studio page** is one page with a clay segmented control
  (`ClayOptionGroup`, options `SCENES | AUDIO`). The segment follows the page
  token, so deep links that request `SCENES` or `AUDIO` open the right half.
- Both halves keep their full existing screens (scene home/editor routing and
  `AudioMixerPage`); the merge removes a dock item, not a function.
- The **Live page** gains a QUICK AUDIO card (stream-audio and microphone
  mutes) calling `RtmpBroadcastService.requestStreamAudioMuted/requestMicMuted`
  — the same proven paths the floating panel uses. The local speaker mute is
  deliberately NOT duplicated in-app: it is device-volume ownership owned by
  the floating panel, and a second owner could double-apply.

## Dead routes removed

- `TOOLS` routing arm and `ToolsPage` (orphan: no nav item, no deep link).
- `else -> StudioHomePage` hidden fifth page and `StudioHomePage` itself.
- `knownStudioPages` (process-death restore) no longer carries
  `"TOOLS"`/`"STUDIO"`; the back-press normalizer still maps stale legacy
  tokens to `STREAM`, so an old restored state cannot render a blank shell.

## Compatibility contract (pinned by `StudioNavSimplificationTest`)

- `EXTRA_OPEN_PAGE` values keep working: `SETTINGS` (floating panel), `SCENES`
  (control-centre designer link), `STREAM`, `ABOUT`, `TERMS`, `PRIVACY`,
  `ACCOUNTS`, and every `SettingsRoutes.*` sub-route.
- Dock highlight: `dockSelection()` maps `AUDIO` → the Studio item, so
  toggling the hub's AUDIO segment keeps Studio lit.
- The floating overlay (`FloatingControlService`) is untouched by this change.
