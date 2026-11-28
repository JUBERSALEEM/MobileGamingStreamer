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
