# Guided startup pipeline repair — 0.5.47

## Incident evidence

The latest physical screenshot is labeled 0.5.45, not 0.5.46. It shows landscape 1280x720 and portrait 720x1280 at 30 FPS with a false same-output warning, plus a contradictory one-group encoder summary. The user reports confirming Android screen/app sharing and then no visible stream or error. No physical logcat/receiver trace was supplied, so a unique device-specific capture/codec/network failure cannot be asserted from the screenshot.

## Phases executed

### 1. Trace actual startup ownership

Read MainActivity's publication/preflight/provisioning/audio/capture callbacks, output-plan construction and service dispatch; RtmpBroadcastService command/foreground/capture/shared/independent setup, status persistence and teardown; OrientationAssignment and its Compose wiring; both profile routing engines; enabled structural/unit tests.

Found a material lost-error bug: service destruction always published generic "Broadcast service stopped", overwriting the specific error already saved/published. An Activity returning from the picker could therefore miss the initial error and see only stopped/READY. Fixed by preserving ERROR/currentMessage through destruction and reporting unexpected termination with the last checkpoint instead of generic success/idle.

A failure in FloatingControlService startup was also inside the same try/catch as stream-service dispatch. It could be misreported as failure to dispatch the stream even when that dispatch had succeeded. Floating restoration is now failure-isolated and dispatch ownership is recorded immediately after Android accepts startForegroundService.

### 2. Correct orientation UI/model

Landscape and portrait at the same quality rung/FPS are different pixel canvases and are permitted. Removed the false cross-orientation same-rung conflict. Duplicate identity and incompatible settings within a lane remain validated. Updated regressions to assert actual canvas dimensions.

Conflict/empty groups no longer display a misleading one-encoder confirmation. Platform pills explicitly say "Move to Landscape/Portrait" and scroll horizontally. The lane model now re-derives when persisted destination profiles change. Changing orientation preserves codec/audio/bitrate fields from the destination's full profile instead of replacing them with defaults. The actual DestinationRouting engine still decides shared versus independent rendering and retains its two-independent-destination limit; the card is not hardware acceptance evidence.

### 3. Add guided pipeline and actual checkpoints

Stream now contains a visible pipeline card. GO LIVE opens an in-app guide:

1. Select platforms using the existing real selection callbacks, or return to Add/Edit configuration.
2. Choose same-output copying or open per-output Video Quality. The plan preview remains visible.
3. Review the existing publication/privacy summary. No automatic publication consent.
4. Grant audio if needed, choose One app/Entire screen, and confirm the actual Android picker. No custom dialog simulates or bypasses system consent.
5. Watch progress advance from the actual Activity/service: preparation, permission, dispatch, service command receipt, validation, capture attachment, encoder preparation and connection.
6. Service-reported LIVE/PARTIAL is shown with a reminder to verify video/audio at every receiver. The guide never invents receiver-side success.

The guide can be hidden/reopened without cancelling. Cancel/Stop retains the existing stop action. Failures reopen the guide with their reason and an explicit Start again action; retry reviews configuration and obtains fresh consent. System permissions require user action; stages do not automatically mark themselves complete on a timer.

The Activity generates a unique attempt ID for each real startup. It travels with the service command. The service acknowledges that exact ID BEFORE foreground/capture/codec setup and records key-free stage/detail in existing app-private state. The Activity polls this journal while visible, so progress/errors can be recovered even if broadcasts were missed while another Activity owned the screen. Progress restoration saves only stage/identity/guide visibility, never endpoint keys or MediaProjection consent.

The capture-result handler now has an outer exception boundary: configuration/plan/handoff errors that escaped earlier branches become a visible class-only startup error. Raw exception messages/keys are not included in the new catch.

### 4. Bounds and cancellation

Preparation has a 120-second bound. Dispatch acknowledgement has a 20-second bound. Service preparation/connection checkpoints have a 45-second no-stage-progress bound, alongside the existing service's outgoing-video startup/recovery checks. Reading/reviewing Android permission dialogs, LIVE and PARTIAL never time out through this Activity-side policy.

Timeout cancellation is attempt-scoped. An unacknowledged command is marked cancelled so late delivery cannot attach stale consent. A missing acknowledgement must not stop a different acknowledged stream. No blind repeated GO LIVE or duplicate provisioning is performed.

These bounds execute on the app's looper while the Activity is running. They are NOT a claim to recover from a hung main looper/vendor codec, native deadlock, OS kill or phone-wide ANR. Existing codec setup/teardown paths were not blindly moved to another thread: doing that without auditing every callback/GL/capture owner risks worse races. Such a hang still needs physical traces/ANR diagnostics. The stored checkpoints and breadcrumbs narrow that next investigation.

### 5. Regression and release gates

Before build: 58 Python source-contract cases passed across startup pipeline/setup/capture/multistream/feedback/privacy/audio suites. Release declarations, duplicate-import and whitespace checks passed. Added six pure StartupPipeline JVM tests (deadlines, user-dialog exemptions, attempt fencing, terminal truth and clock anomaly); corrected two orientation regression expectations and strengthened destruction cleanup coverage. Full Android compile/tests/lint, signing/packaging and emulator checks are required in the release APK workflow; record its final result in GitHub release notes. Do not waive a failing test.

## Physical acceptance still required

- Confirm installed build badge is 0.5.47 (57 was versionCode for 0.5.46; this build uses 58).
- Reproduce the exact two-output landscape720p30/portrait720p30 setup: no false duplicate warning, actual independent plan, both receivers checked.
- Same-output mode: selected destinations share an encoder; no implicit endpoint substitution.
- Confirm sharing, deny sharing, deny audio, cancel during permission, background/return and rotate before/after handoff. Correct popup/result; no late capture-test start.
- Invalid key/network denial/unsupported encoder/foreground permission failure: specific error survives service destruction and Activity reopening.
- Verify checkpoint stops and messages on actual failing phone. An emulator launch does not exercise authenticated YouTube provisioning, BGMI capture or real multistream sockets.

If the patched APK still fails after sharing, report installed build, last checkpoint/detail, whether a foreground capture notification appears, destination/profile selection, Android/device model and redacted diagnostics. Do not send keys or OAuth tokens. The next fix must follow that evidence, not an invented guarantee.
