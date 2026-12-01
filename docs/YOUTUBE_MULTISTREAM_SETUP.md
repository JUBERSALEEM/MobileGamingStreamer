# Direct + RTMP startup guide (0.5.48)

## What was wrong
The app rejected any manual YouTube ingest alongside Direct based on the public
hostname, even with different keys. It also incorrectly required the backup
hostname for vertical. Public ingest hosts do not identify a channel, event or
orientation. Preflight now compares publishing identities: duplicate URLs and
same YouTube keys (including across RTMP/RTMPS and a/b hosts) remain blocked.

## Setup
1. Open GO LIVE. The floating in-app guide stays open while configuring output.
2. Sign in using Google's real login and select YouTube Direct if wanted.
3. Add RTMP with the platform's server URL and a **distinct** key, or edit a saved
   destination. Saving selects it; check the actual ON/OFF destination toggle.
   The normal save-status message reports errors; closing the editor is not proof
   that the save succeeded. Keys remain encrypted and are never shown again.
4. For optional YouTube vertical, enable the feed, paste Studio's matching URL and
   second key, then DONE · SAVE VERTICAL. Use the server Studio actually provides,
   not a guessed backup address. Turning it off is explicitly marked Skipped.
5. DONE moves to output. Save each destination's orientation, quality, FPS and
   bitrate in the embedded editor. Saved is not a network test. Dual feeds enforce
   landscape horizontal and portrait/Fit vertical while respecting saved quality.
   Select audio mode; no Android microphone or capture permission is bypassed.
6. Review the actual output plan and publication settings. Same complete profiles
   can share encoding; independent output paths retain their two-output limit.
   Direct + vertical + another independent RTMP is not an unlimited three-encoder mode.
7. Confirm publication and Android permission dialogs. Follow real service,
   capture, encoder and connection checkpoints. Errors are not marked Done.
8. Check video and audio on every receiver. Local connection is not remote proof.

## Critical same-event limitation
Direct provisions a **new** YouTube event. A saved manual or vertical key may be
associated with a different event. Same channel and same ingest hostname do not
make two outputs one horizontal/vertical broadcast. The app does not create or
verify Studio's second-key association. Do not assume a key configured on an old
event joins the newly provisioned Direct event. YouTube must associate the keys
with the actual event before it starts; the current UI is not a manual Studio
association hold/verification workflow. Direct + distinct RTMP is accepted, but
same-event authenticated dual-format success has NOT been established here.

The service waits for both selected YouTube feeds' local connection callbacks
before requesting LIVE, in either callback order. Reconnect/failure clears pending
readiness. This prevents the previous horizontal-only transition; it does not
prove Studio has linked the second key or that video has reached both receivers.

Reference: https://support.google.com/youtube/answer/2474026

## Validation
Policy tests cover distinct-key acceptance on primary/backup and RTMP/RTMPS,
key collision rejection, malformed/missing keys and both-feed LIVE readiness.
Source checks cover embedded setup editors and preserved consent boundaries.
APK workflow retains Kotlin unit tests, lint and internal install/launch smoke.
Physical authenticated same-channel multistream and audio still need device tests.
