# 0.5.44 restoration and streaming analysis

## Baseline
Restored entire tracked tree from 8256edf0d6876ff17ba146311c36111954e18e02
(the root pre-deletion archive's source). Forward restoration commit 1e1c308
preserves branch history. No main/other branch or existing release was rewritten.
Previous rewrite is recoverable at e64f190; local safety archive is ignored under
build/restore-safety. This supersedes the prior no-old-UI requirement by explicit
user request. The original UI/theme and routes are now active again.

## Confirmed code defects and corrections
- Independent-output bitrate requests only called RootEncoder `display`, which
  is null in DualOutputEngine mode. Added per-MediaCodec runtime setParameters
  routing using each output's own profile limits, reporting only successful
  retunes. No API call, re-prepare or projection consent is needed to retune.
- Floating controls were shown only after YouTube provisioning and projection.
  Show them immediately after GO LIVE validation, before any network call.
  Added Activity-side startup STOP handling on the same package-local command
  channel, because the broadcast service does not exist during provisioning.
- Direct and chat constructed separate OAuth suppliers and invoked blocking
  Play Services authorization repeatedly. Share one supplier and reuse its token
  in memory for at most five minutes, with invalidation/revoke retained. Never
  persist or log bearer tokens. Add a single refresh/retry on an explicit 401
  during provisioning, not on an ambiguous timed-out resource creation.
- Provisioning rejected RTMPS ingestion despite the transport supporting it.
  Use the existing RTMP(S) validator for both reuse and final endpoint validation.
- A reusable broadcast could retain a privacy value different from the user's
  current selection. Only reuse matching privacy; never silently make an existing
  private broadcast public. New metadata defaults to Public, saved choices stay.
- Set editable YouTube/custom output defaults to 1440p (2560x1440 landscape,
  1440x2560 portrait), 30 FPS. One-time profile migration resets quality/FPS/auto
  bitrate as requested; later independent profile edits remain persistent.

## Limits / non-negotiable acceptance
This is code analysis, not evidence that every reported device/network failure
has the same cause. No user token, server log, device trace or RTMP receiver was
supplied. Google account grant, live-enabled channel, API project quota/config,
valid destination key, upload bandwidth, codec capability and Android capture /
audio/overlay permissions remain required. YouTube resource allocation cannot
be made instant or bypassed. Custom-only GO LIVE already bypasses YouTube API.
Floating controls reflect actual phases; LIVE is not fabricated from a token or
socket connection. Public visibility is disclosed and does not override explicit
saved private/unlisted selections. No live account mutation is done by CI tests.

## Validation
Pending full Gradle tests/lint, release assembly, signing and emulator launch.
Target: 0.5.44 versionCode 51, same package/signing identity for upgrades.

Follow-up checks: optional YouTube dual layouts also use 2K/30, so a hidden
60-FPS override cannot defeat the visible settings. Startup Stop receiver lives
until Activity destruction (not only while its screen is visible). Added tests
for both independent retunes, per-profile clamps, sibling codec failure isolation,
RTMPS provisioning, privacy-compatible reuse and 401 reservation/no-duplicate
mutation semantics. The first session stats fetch now has no artificial 10-second
delay; normal 60-second cadence/backoff and quota protection remain unchanged.

Run 46164315817 executed 2,419 tests, one stale default expectation failed;
run 46164639294 executed 2,422 tests, one source test picked the new startup
receiver instead of the existing scene-delivery receiver. Expectations now name
the explicit legacy seed and the specific scene receiver; assertions retained.

Additional concrete floating telemetry defect: independent OutputPipeline discarded
its real onNewBitrate callbacks and the service exposed only the single-encoder
ABR measurement, so floating controls could continue to display unavailable even
when dual encoders sent media. Wired generation-checked transport measurements
through engine/session callbacks into the existing status channel. The headline
is explicitly the first planned output; each output has its own measured detail.
Measurements clear on failure/reconnect/stop, and a stale session cannot overwrite
new-session metrics. No requested target is passed off as measured throughput.

Review also clears the pending Google-grant wait before broadcasting STOP. This
prevents the Activity's new startup receiver from re-entering cancellation on its
own echoed command while the user is in account consent.

Run 46165169023: unit tests passed; lint correctly caught the new startup STOP
receiver's legacy registration overload. Switched to ContextCompat's explicit
NOT_EXPORTED registration across Android versions (no lint suppression). Further
review drops measured-rate callbacks unless that output is currently LIVE, so a
late transport callback cannot restore stale metrics during recovery.

YouTube parser also ignored `rtmpsIngestionAddress`, forcing plaintext RTMP/1935
even when Google supplied TLS/443. Prefer the valid API-supplied RTMPS endpoint,
with the original supplied RTMP fallback. This can avoid carrier/firewall port
1935 blocks; no user-entered Custom RTMP hostname/key is rewritten. Added a full
provisioning test proving the TLS address flows to the final publish URL.

## Green release validation
Source 5795dd0b39bd786c6679d7cbb18936e2bec43177 passed full release workflow
46165878757: unit tests and executed-test gate, Android lint, release assembly,
pinned certificate, zipalign, byte-copy equality, packaging and API 34 emulator
install/launch. Only failure-only diagnostic/upload steps were skipped.
APK version 0.5.44/code 51, package unchanged, all four ABIs. SHA256:
14c76863b6e4f77a672c8a041f3ab79812898e8f3c6403d0d595a76856c3b501.
Publication uses the successful source run's artifact without rebuilding. Added
a publication cross-check of source JUnit totals and zero skipped tests in the
completed log. Physical-device/network/API-project acceptance remains pending.

## Published verified APK
Verified publication run 46166674626 succeeded. Its source-log cross-check:
207 JUnit reports, 2,427 cases/executed, 0 failed, 0 errors, 0 skipped.
Release: v0.5.44-release.693 (prerelease), target 5795dd0b39bd786c6679d7cbb18936e2bec43177.
Asset MobileGamingStreamer-0.5.44-release.apk, 59,000,334 bytes, state uploaded.
GitHub asset digest equals the build attestation SHA256 above. No rebuild was
performed during publication; older 0.5.42/0.5.43 releases were not overwritten.
Current branch retains forward history; main was not reset or force-pushed.
