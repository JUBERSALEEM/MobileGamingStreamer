# YouTube Dual-stream (horizontal + vertical)

Status: **IMPLEMENTED IN SOURCE, NOT DEVICE VERIFIED, NOT RECEIVER VERIFIED.**

## What it does

One YouTube channel, one broadcast, one watch URL, shared chat. Two independently
encoded feeds publish to that broadcast:

| Feed | Orientation | Resolution | Frame rate | Endpoint | Key |
| --- | --- | --- | --- | --- | --- |
| Horizontal | Landscape 16:9 | 2560×1440 | 60 fps | YouTube Direct (provisioned) | Primary stream key |
| Vertical | Portrait 9:16 | 1080×1920 | 60 fps | RTMPS Stream URL from Live Control Room | YouTube's **second** stream key |

The vertical feed is composed from the capture on its own canvas (FIT scaling,
never center-cropped). It is not a copy of the horizontal feed.

## Why the earlier setup failed

Direct and Custom RTMP both used `rtmp://a.rtmp.youtube.com/live2`, the primary
ingest. YouTube rejects a second ingestion on that URL: *"More than one ingestion
is using the primary URL."* Nothing in the app checked for this before GO LIVE.

## Preflight (before any connection)

`YouTubeDualStreamPolicy.preflight` (pure, `destinations/YouTubeDualStream.kt`)
refuses with a named reason when:

1. a URL is not a usable `rtmp://` or `rtmps://` address;
2. the vertical feed is selected without the YouTube horizontal feed;
3. the vertical feed uses YouTube's **primary** ingest (`a.`), which the horizontal feed
   already uses, or a non-YouTube host. The vertical feed uses the **backup** ingest (`b.`);
4. the vertical feed has no stream key;
5. two targets publish to the same URL or the same stream key;
6. a generic Custom RTMP destination points at a YouTube ingest while the YouTube
   horizontal feed is selected.

Refusals never include a URL or key. The check runs before routing, so a refused
session never starts a connection.

## Manual setup (required)

The Data API does not expose the vertical canvas setting or the second stream key.
The app therefore does not assume OAuth provides the key. The Accounts page lists
these steps:

Prerequisites for editing the vertical layout in YouTube Studio (shown in Studio's
"Vertical layout editing" dialog):

- Schedule the stream on the Manage page.
- Turn off Autostart, and start sending the ingestion, before editing the vertical layout.
- Turn off HDR in your encoder. The app sends SDR video only.

Steps:

1. Open the live stream in YouTube Studio and go to the Stream settings.
2. Set the vertical preview's output to **Encoder** and choose the **RTMP(S)** protocol.
3. Copy the **RTMPS** Stream URL from Live Control Room. It must start with `rtmps://`.
4. Select the **second** stream key for the vertical feed and copy it. Use the **backup** RTMPS Stream URL (`b.rtmps.youtube.com`) for the vertical feed. The horizontal feed keeps the primary URL.
5. Paste the RTMPS Stream URL and the second key into the app. The horizontal feed keeps the primary key.
6. Add the vertical feed **before** the broadcast starts. YouTube does not accept it afterwards.

## Key and endpoint storage

- The vertical **server URL** (non-secret) is stored in the `youtube_dual_vertical`
  preferences file.
- The vertical **second key** is stored only in `StreamKeyVault` (AES-GCM, Android
  Keystore). It is never written to preferences, logged, shown after saving, or
  included in a `toString()`.
- No account-specific endpoint or key is hardcoded.

## Partial connection reporting

The vertical feed runs as an independent pipeline in the existing dual engine. The
status reads "Partly live (n of N)" when one feed is connected, and "LIVE" only when
every selected feed is live. A feed that fails after startup does not end the
session while another feed is still delivering. A feed that fails during startup
rolls the whole session back with a named reason.

## Custom RTMP

Generic Custom RTMP is unchanged for non-YouTube servers, and for a YouTube ingest
used alone (without the YouTube horizontal feed). It is refused only when it would
collide with the YouTube horizontal feed.

## Limitations

- **Vertical destination (decided on senior-developer recommendation, 2026-11-25).** The horizontal feed keeps
  the primary ingest. The vertical feed uses the backup ingest with its own key. This reverses the earlier rule that
  the vertical feed never uses the backup ingest. YouTube's error ("More than one ingestion is using the primary URL.
  Send one stream to the primary ingestion URL and one stream to the backup URL.") names this split, and the primary
  ingest cannot carry two ingestions. Risks, not yet verified on an account: YouTube may warn when the primary and backup
  streams differ in resolution (here 2560×1440 against 1080×1920). Its failover pairing rules may also apply to the
  two feeds. Receiver-side confirmation is required before this is treated as working.
- **Autostart (changed in code; account test pending).** Dual-stream broadcasts are created with
  `enableAutoStart: false`, so Studio's vertical layout editor is available. Direct and single-output
  broadcasts keep `enableAutoStart: true`. The horizontal feed requests LIVE explicitly once its
  transport is confirmed (`RtmpBroadcastService`, `DualCallbacks.onPipelineLive`, once per session).
  Limitations: a reused broadcast keeps its stored Autostart setting, so an older broadcast with Autostart
  on still starts on ingest. If the horizontal feed never goes live, no LIVE request is made and the
  session ends at the startup deadline. A YouTube verification failure in dual mode is recorded in
  diagnostics and does not stop the session. These behaviours are not verified on an account.
- **Start order (open).** Studio's dialog implies ingestion can be running before the
  layout is edited. Step 6 above says the vertical feed must be added before the broadcast
  starts. These two statements are not reconciled and need an account test.

- Receiver-side confirmation on YouTube is required. Two RTMP clients or two
  initialised encoders do not count as success.
- Device-side capability of 2560×1440 at 60 fps together with 1080×1920 at 60 fps
  on the same device is not verified. The capability gate refuses by name when the
  device cannot encode it, and never lowers the output silently.
- The YouTube lifecycle transition to LIVE is driven by the horizontal feed only.
- The `a.`/`b.` host convention is treated as primary/backup. This follows the
  Live Control Room naming seen in the documentation; confirm it on a real account.

## Custom RTMP (Manual RTMP) regression

- The Manual RTMP server field starts blank. It no longer starts at YouTube's primary ingest.
- Before a server is saved, the Manual RTMP leg is built from the live server field in memory
  (`MainActivity.liveCustomRecords`, `CustomDestinationPolicy.withLiveManual`). Before this fix, GO LIVE
  silently dropped the leg until the user pressed Save, which looked like Custom RTMP had disappeared.
- The record is not persisted by this path. Pressing Save still writes the store.
- A Manual RTMP URL on a YouTube ingest is refused by name when YouTube is also selected
  (`YouTubeDualStreamPolicy.preflight`, rule 6).
- Not verified on a device.
