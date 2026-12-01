# ARCSTREAM floating HUD and source-aware audio implementation

## Status — implementation checkpoint, NOT release acceptance

The Kotlin application has been modified, not an HTML prototype. The existing
WindowManager overlay, service, receivers, chat controller, lifecycle state,
position policies and stop-confirmation owner remain in use. No second overlay,
broadcast lifecycle, capture recorder or competing poller was added.

**Verified:** full Gradle tests/lint/release APK, production-View render tests and
API 34 install/launch. **Not yet verified:** human visual comparison, actual overlay
interaction over a game, physical S25 Ultra audio, battery/thermal/latency. Do not ship or mark
all acceptance boxes complete based on the checks below.

## Git integration

The checkout initially exposed the published baseline as uncommitted changes on
an older shallow tip. A first fast-forward was refused because shallow history
hid the common ancestor; the safety snapshot was immediately restored. Fetching
full history confirmed e1dc6cb as the common ancestor. The branch was then safely
fast-forwarded to its already-published remote tip (5f719f1), and the isolated
implementation delta restored. No reset, force push, branch switch, or unrelated
source overwrite was used. Safety stashes remain available locally.

The build version is 0.5.49/code60 so validation cannot overwrite the published
0.5.48 APK. Only the existing APK workflow is used; no separate emulator/AAB/
publication workflow. No public release is created for this unverified checkpoint.

## Existing architecture, traced before insertion

| Stage | Actual implementation / ownership |
|---|---|
| Microphone capture | `ProcessedMixAudioSource`, `SafeMicrophoneManager`, `MicrophoneAudioSourcePolicy`; optional Accessibility-created manager retains the existing disclosure/permission path. |
| Capture source | Existing policy selects DEFAULT for the Accessibility/built-in path, VOICE_RECOGNITION for external input, MIC fallback. No proprietary Samsung API. |
| Playback capture | Android MediaProjection AudioPlaybackCapture for MEDIA, GAME, UNKNOWN. Other apps' opt-out/protected/voice-communication audio is not promised capturable. |
| Mic-only / mixed modes | Independent microphone and (when selected) game AudioRecords. PCM16, 48 kHz stereo in the service prepare path. |
| Game-only mode | Existing RootEncoder `InternalAudioSource`; new `CustomAudioEffect` insertion processes its captured PCM without creating a microphone or another capture. |
| Buffering | Two existing four-frame bounded queues; oldest dropped on overflow. The mixed worker waits at most 20 ms for microphone then consumes available game data. These are not sample-accurate synchronized reference signals. |
| Threads | Existing capture callbacks and mixer thread; no extra audio thread or disk I/O in DSP. Immutable volatile setting snapshots are read in callbacks. |
| Existing voice DSP | High-pass/rumble filtering, adaptive downward noise reduction, gentle gate, speech-qualified gain, compressor and presence EQ. |
| Native effects | Existing session-owned AEC/NS availability/enable checks and release-on-failure. Effects are skipped on the built-in Accessibility speaker-preservation path. Actual enabled state is queried, not inferred from settings. |
| Mixing | Independent mic/game gain and mic mute, existing protective PCM mixer, then new stream master gain/linked peak ceiling. |
| Encoder | Existing `GetMicrophoneData`/Frame path feeds shared or dual encoder pipelines. Service prepares 48 kHz stereo / 128 kbit AAC. No encoded/audio packet fanout changed. |
| Local speaker | Existing `SpeakerMutePolicy` controls MUSIC volume with ownership-aware restoration. This is device music-volume control, **not** an app-owned game playback DSP path. |
| App-owned media | `SceneVideoPlayer` uses MediaPlayer but explicitly sets volume to zero. No audible local monitor AudioTrack exists in the capture path. |
| Routing | Existing preferred-device selection and recovery reattachment retained. A headset change is re-evaluated at capture attach/recovery, not claimed to be seamless sample-accurate live routing. Bluetooth support remains limited to routes Android exposes through existing selection. |

## Implemented processing

### Microphone

Audio Studio toggles software voice processing, noise reduction, speech-qualified
AGC and presence clarity. Noise reduction has a real dry/wet blend. Input gain is
bounded to 0–2. Natural, Voice Focus and Strong Noise Reduction select real
parameter combinations; subsequent individual edits are custom settings.

Natural bypasses software noise reduction, AGC and presence, retaining the gentle
high-pass/compressor while enhancement is enabled. Full software bypass copies
microphone PCM before voice processing; independently selected input gain and
platform/firmware processing are not bypassed. This is not a raw hardware ADC mode.

Native NS is enabled/disabled to follow the enhancement/noise toggle when the app
owns a native effect. Software reduction/gating is skipped when native NS is
actually enabled, preventing double noise suppression. Native NS exposes no
portable strength API; the software blend is explicitly labelled as such.
AEC remains the existing route-dependent capture effect and is reported rather
than presented as a universal echo-removal guarantee. No native AGC is added on
top of software AGC. Software AGC retains bounded boost and speech qualification;
when the software detector is bypassed/native NS owns reduction, boost is not
assumed safe. Existing compressor remains one microphone dynamics stage.

Input peak, post-gain/pre-ceiling master peak and overload-frame count are real
PCM measurements. They are snapshots, not calibrated dB SPL or LUFS meters.
A dedicated de-esser and WebRTC APM were not integrated. WebRTC would require an
actual maintained native dependency/ABI/build/latency assessment; this patch does
not claim APM or Samsung DSP quality. The existing light JVM chain is reused.

### Game stream copy

`StereoGameProcessor` has bounded low-frequency balance and high-frequency clarity
filters, optional gentle stereo-linked dynamics, and true bit-exact bypass.
Competitive mode slightly reduces bass, adds restrained clarity and disables
compression. Immersive adds modest bass; Balanced uses restrained tonal shaping
and optional dynamics. No noise suppression, gate, AGC, widening, crossfeed,
channel summing or lookahead is used on game PCM. Identical gain is applied to
both channels. Transient/listening quality still requires real A/B tests.

The effect runs before mixing in the split source and via RootEncoder's existing
CustomAudioEffect hook in game-only capture. It does not modify the other app's
local playback. Game level is independently adjustable 0–2.

### Stream master

`StreamMasterProcessor` adds a bounded 0–1.5 master gain and optional linked
instantaneous peak ceiling at 31,000 PCM units. The existing mixer's protective
nonlinearity remains; therefore disabling the new ceiling is **not** an unsafe
unbounded mixer bypass. PCM16 saturation is always bounded. The ceiling is not
marketed as a transparent lookahead/true-peak limiter. A future floating-point
mixer could improve pre-limiter overload handling; that is outside this patch.

### Local playback

Audio Studio explicitly displays Unsupported and explains ownership. No fake
speaker EQ, Dolby, Adapt Sound, spatial toggle or bass slider is offered. A new
monitor would risk feedback and duplicate game playback, so none was added.

### Persistence / state

Bounded finite values are persisted in `audio_studio_v1`. Preferences are loaded
outside audio callbacks; volatile immutable snapshots carry live updates in the
same application process. Per-source Active, Unsupported, Bypassed and Disabled
states depend on attached capture and source availability, not just checkbox
values. Native AEC/NS read their actual enabled state. Reset restores defaults.
Prepared-but-not-running split capture is not reported Active. Full error-state
telemetry and calibrated loudness measurements remain future work.

## Floating redesign mapping

- Dedicated `ArcOverlayStyle`: near-black/navy translucent surfaces, cool text,
  blue active gradients, green LIVE, red destructive actions. Runtime styling is
  independent of application appearance; no clay drawable backs the live pill.
- Normal pill: single horizontal row, inline compact metric icons, brand where
  width permits, real/unavailable values, right expand target, bounded sizing.
  Narrow rows use weighted cells/auto-sized text; screen-fit needs runtime checks.
- Header: identity, service status, collapse/hide; STREAM/CHAT/SETUP use illuminated
  active tabs. Fixed bounded card dimensions retain tab contents while switching;
  outer scrolling preserves access on short displays.
- Stream: compact two-column encoder information and real output diagnostic line,
  title, four statistic cells, manage-destinations navigation and safeguarded stop.
  No per-output restart/stop button is invented. Existing output diagnostic records
  are presented as individual rows with generic output icons, preserving the exact
  service-supplied text. No status is inferred from a platform name. Destinations cannot be added live by this shortcut.
- Chat: real existing account linking, polling, message list, outbox, sending and
  error states retained; dark styling and blue accessible send control applied.
- Setup: existing independent speaker/stream/mic controls; real supported bitrate
  requests; refresh, chat, settings; Audio Studio Activity shortcut. No fictitious
  Auto bitrate preset or proof of applied bitrate was added.
- Merged-layout preference, drag handling, positions/clamping, secure-window flag,
  overlay permission flow, receiver and ticker cleanup remain the existing owners.
- Exact screenshot matching, custom icon-language polish and all four runtime
  screenshot comparisons remain **unverified/incomplete**. This is not a claim of
  pixel parity to the attached image.

## Validation actually performed

- Pure Kotlin/JVM harness: **2,391 passed, zero failed**, including 8 new DSP tests.
  The repository harness uses local Android/media/JUnit bridges; scratch-only
  compatibility changes expanded wildcard Assert imports and added byte-array
  assertion support. This is **not** Gradle/JUnit/Robolectric device execution.
- Android preference round-trip/source-state and production View-render tests
  passed in the full Gradle/Robolectric run.
- **78 Python source-contract checks passed**; release-readiness source audit
  passed; 465 Kotlin files checked with zero duplicate imports.
- AudioStudioActivity + settings store + DSP model compiled against actual API 35
  android.jar. New pill/style/metrics Views also compiled against API 35, using
  scratch-only palette/Compose bridges. These bounded compilation checks do not
  compile the entire app/service/resources or prove an APK build.
- Executed PCM smoke: finite/bounded parameters, byte-exact bypass, peak ceiling,
  overload detection and anti-phase stereo preservation passed.
- Game DSP microbenchmark: 5,000 10 ms/48 kHz/stereo frames took ~63 ms on warmed
  sandbox JVM. This is only kernel timing, not full engine CPU, GC, Android latency
  or S25 performance. No algorithmic lookahead was added; existing queue latency
  remains and was not physically measured.
- **Full APK workflow passed:** Gradle unit tests (including new preference and
  actual-View render tests), Android lint, signed release APK/package attestation,
  API 34 install/launch and process alive after 10 seconds.
- Verified application commit: `4bbb541d79316d1a1e6d5004b0ef5cb4f41ab555`.
- Run: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46228262105
- Version 0.5.49/code60, APK `MobileGamingStreamer-0.5.49-release.apk`, 59,180,662 bytes.
- APK artifact: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46228262105/artifacts/15297007825
- Render artifact (includes the four ARCSTREAM states plus existing screenshots):
  https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46228262105/artifacts/15296549499
- Artifact download to this sandbox failed at GitHub's backing blob-storage host
  (network restriction). Therefore images were generated by passing tests, but
  **not visually inspected or compared** here. Idle/unavailable state is rendered,
  not an authenticated live stream. No mock metrics were added to production.
- API 34 smoke is install/launch only, not manual floating drag/mutes/bitrate/stop
  interaction or physical audio. No public release was published.

## S25 Ultra acceptance matrix — NOT TESTED

Run with explicit screen/mic consent and a private receiving stream. Save matched
raw/software-bypass and processed recordings at equal perceived loudness. Test
quiet speech, word beginnings/endings, fan noise, background talking, gunfire,
footsteps, dialogue/music and sudden peaks. Repeat built-in mic + speakers,
wired/USB headphones and Android-exposed Bluetooth routes. Record actual audio
source/device IDs, enabled effect descriptors/session ownership, sample rate,
channel count, callback frame lengths, route changes, peak/clip counters, end-to-end
latency, thermal state, battery drain and CPU for 10/30/60-minute runs. Verify
speaker mute does not mute stream, stream mute leaves local playback, and mic mute
preserves game. Test stop/recovery/permission revocation and effect cleanup.

None of those physical scenarios has been run on an S25 Ultra here. There is no
S25-specific tuning certification, proprietary Samsung integration, universal
system speaker enhancement or quality guarantee on other Android devices.

## Install / verify this checkpoint

1. Open the APK artifact link while signed into GitHub, download the ZIP and extract
   `MobileGamingStreamer-0.5.49-release.apk`. It uses the existing pinned signing identity.
2. Install/update on a test phone. Preserve Android's overlay, microphone, capture
   and Accessibility disclosure/consent decisions; no test bypass is in production.
3. Open the floating controls. Check pill, STREAM, CHAT and SETUP at both orientations,
   drag to every edge, collapse/reopen and rotate. Confirm saved position/clamping.
4. In SETUP open Audio Studio. Begin with Natural or software bypass at unity gain;
   compare Voice Focus and the game profiles while monitoring real PCM peaks.
5. Test all three existing mute controls separately and request a supported video
   bitrate. Verify receiver audio/video; requested bitrate is not proof of application.
6. Confirm global Stop still requires the existing second confirmation. Check that
   local music volume is restored when this overlay owns the mute.
7. Review generated UI PNGs against the supplied reference before visual sign-off.

This checkpoint does not mark full visual or S25-specific acceptance complete.
