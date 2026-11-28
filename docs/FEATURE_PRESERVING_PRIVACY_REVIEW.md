# Feature-preserving privacy and permission hardening

Scope: preserve screen streaming, microphone/game-audio modes, optional in-game microphone Accessibility compatibility, speaker controls, floating UI, YouTube Direct and chat, custom destinations, and Twitch chat. Signing/AAB work is deliberately excluded. This is not a legal opinion or Play approval certification.

## Source reviewed

- AndroidManifest.xml and xml/mgs_mic_accessibility_service.xml.
- capture/MgsMicAccessibilityService.kt: window-state event subscription, ignored event handler, canRetrieveWindowContent=false; microphone manager constructed through the service path.
- MainActivity.kt: Accessibility disclosure/settings action, MediaProjection and audio permission routing, floating-settings routing.
- AppShell.kt: prominent microphone compatibility dialog and accept/dismiss actions.
- ProductPages.kt and docs/privacy-policy.html: in-app/hosted-source policies.
- studio/accounts/AccountsPage.kt and chat/ChatAndroidWiring.kt: account explanation, in-memory Google tokens, cache invalidation and attempted grant revocation with fallback.
- diagnostics/CrashCapture.kt: locally persisted reports/breadcrumbs and explicit copy/share surface.

## First hardening pass implemented

1. Central, versioned microphone compatibility disclosure explains service purpose, actual event subscription/ignored callback, no screen-content retrieval/UI automation, audio-sharing limits, destination transmission, continuing versus granting permission, decline and disable routes. It does not promise that Android permits every game/device combination.
2. Explicit NOT NOW dismiss action. Long disclosure text scrolls inside a bounded region so dialog actions remain accessible on smaller displays (needs device/large-font verification).
3. Only the affirmative in-app action records disclosure version and acceptance time in local app preferences. Android Accessibility enablement, RECORD_AUDIO, and MediaProjection consent remain separate. This record is NOT a claim that every enabled-service entry path is now gated; a user can still open Android settings directly.
4. Corrected in-app policy's false claim of no active Accessibility event subscriptions. No event subscriptions or microphone implementation were changed in this pass.
5. In-app and hosted-source privacy policies now explain YouTube broadcast creation/binding/LIVE/COMPLETE, statistics, chat, submitted metadata and Public visibility, rather than describing only chat authorization.
6. Disclosed local diagnostics and user-initiated report sharing; warned against publicly posting keys/tokens. Explained that clearing local app data does not delete provider-held streams/recordings.
7. Corrected RECORD_AUDIO description to include playback-capture eligibility, not microphone alone. Account-link explanation now lists broadcast control and stats as well as chat.
8. Added provider privacy/terms/access-control URLs. These are explanations, not a replacement for publicly hosting the app's own policy.

## Remaining work before calling this production-safe

### Consent/permission behavior

- Device-test every enable/decline/revoke path and large-font/landscape dialog layout. Source checks do not prove UI readability.
- Add/review a concise pre-broadcast summary: selected screen/audio, destination(s), public/unlisted/private setting, and stop route. Do not repeat an enormous generic consent on every click; clearly expose what is about to be shared.
- Audit the direct-Android-settings Accessibility enablement path. If a versioned app-side acceptance is enforced before the compatibility recorder is first used, show the disclosure and allow refusal rather than silently stopping audio or disabling other stream modes.
- Request each permission contextually. Keep Android screen-capture consent for each required session, visible foreground indication and explicit STOP. Do not re-request after denial in a loop or pretend optional overlay permission is the same as microphone consent.
- Never infer screen sharing or microphone permission from the locally recorded disclosure version. Do not set isAccessibilityTool=true: this app's primary purpose is streaming, not disability assistance.

### Data/security behavior

- Audit every diagnostic/log/export call for stream-key/token/URL-query/chat-content leakage, including third-party library logs and exception messages. Existing scrubbing is defense in depth, not proof every caller is safe.
- Provide clear per-destination credential removal and local diagnostic clearing. Provider unlink/revocation, clearing local data and deleting remote recordings are different actions; do not promise all three from one button without implementation.
- Preserve custom plain-RTMP compatibility but show a clear unencrypted-transport warning when selected. Prefer RTMPS when the provider supports it; do not silently rewrite arbitrary endpoints.
- Verify that disabled microphone and paused video stop the relevant data contribution, that projection revocation releases capture, and that overlay dismissal does not secretly stop or extend unrelated capture.
- Verify actual retention limits for session chat buffers, logs and crash data. Document measurable retention behavior rather than invent a number of days.

### External declarations that source edits cannot complete

- Publicly host and test the privacy URL. Keep the published policy consistent with the exact build; repository HTML is not proof of hosting.
- Complete accurate Accessibility and foreground-service declarations with a real-device video showing setup, full disclosure, accept AND decline, active stream, and stopping/disabling the feature. Optionality and consent do not guarantee the microphone-concurrency use case is accepted.
- Review the broad YouTube OAuth scopes, production OAuth identity/verification, YouTube API terms and quota behavior. Do not claim API-free/unlimited chat or provider endorsement.
- Complete Data safety based on the real data flows and Google's definitions/exemptions, including SDKs. Do not automatically answer 'no data collected' just because the developer operates no server. Conversely, do not assume every user-directed transfer is reportable without checking the form guidance.
- Provide a private support/privacy contact route. The existing public GitHub issue tracker should not be the only way to discuss sensitive privacy problems; a real developer-controlled email is needed from the owner, not an invented address.
- If no app-owned accounts are created, do not add a fake 'delete account' feature. Clearly distinguish disconnecting Google/Twitch from deleting those provider accounts.

## Verification and status

- scripts/test_permission_disclosures.py: four passing source/XML consistency checks (core permissions/services preserved, disclosure/event behavior matches, affirmative-only version recording, both policies cover broadcast/statistics/diagnostics).
- scripts/test_go_live_feedback.py: three passing existing source checks.
- Duplicate-import scan and release-readiness source audit passed.
- No Android compilation, runtime consent test, new APK, workflow dispatch, push, external hosting change or Play submission was performed in this pass. Existing audio/capture/overlay service implementations and manifest permissions were preserved.

The remaining policy-sensitive question is whether this precise Accessibility-assisted microphone behavior is permitted—not whether a privacy paragraph can make an otherwise prohibited mechanism acceptable. Keep the feature, examine the mechanism honestly, and obtain review rather than asserting another app's listing guarantees approval.


## Follow-up implementation (code 55)

- Added a feature-preserving pre-broadcast review of destination labels, selected audio, YouTube visibility, destination retention/publication and stop routes. It does not show stream keys or server URLs. Unknown capture scope is left to Android's subsequent picker, not claimed in advance.
- Added a specific warning for selected plain-RTMP endpoints, including the optional vertical feed. No RTMP destination is blocked or rewritten.
- If Accessibility was enabled directly in Android Settings and the current disclosure version is not accepted, microphone-enabled GO LIVE now opens the disclosure first. Declining does not disable the service globally or remove other streaming modes. Accepting resumes through broadcast review without reopening Android settings unnecessarily.
- Broadcast summary acceptance is invalidated when the displayed summary changes. This is an app-side review, not a substitute for Android permissions.
- Crash report prompt now says redaction is attempted and asks users to review before sharing, rather than guaranteeing that every secret was removed.
- Added five Kotlin formatter tests and a source guard for the direct-settings/summary routes. No microphone/game/audio service or manifest capability was removed.

External steps remain: real-device consent/revocation tests, comprehensive log/SDK audit, public policy hosting, private support contact from owner, Play/OAuth declarations and review. An ordinary source change cannot guarantee approval of this Accessibility use case. Signing/AAB work remains explicitly out of scope.

## Pushed verification result

- Source commit: `7e2efe393877b152731ebb2cedd61d64e950477c`.
- APK-only workflow [46186103498](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46186103498) completed successfully: unit tests, executed-tests gate, lint, APK assembly/signature/alignment, and emulator installation/launch/10-second process liveness passed.
- Earlier run 46185621102 failed a timing-sensitive disconnect test whose lifetime-zero assertion included legitimate cold-start authorization. The assertion now compares against the pre-disconnect baseline; no test was disabled. This is not proof that every possible in-flight OAuth/revocation race has been audited.
- Development APK: **0.5.44 (55)**, **59,033,102 bytes**, [artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46186103498/artifacts/15279833924).
- SHA-256: `65fb726f38e103303dc43f6eec0bb930256f7bf2c280848a81f5229e3d1fed44`.
- Existing development signing certificate retained as requested; this APK is not represented as a Play upload artifact.
- [PR #3](https://github.com/JUBERSALEEM/MobileGamingStreamer/pull/3) targets the renamed `Primary` branch. It is open, not merged. Session work remains on the fixed `arena/335c0c6e-mobilegamingstreamer` branch, recreated on GitHub for the push. No branch switch or push to Primary was performed.
- No auxiliary CI or publication workflow was dispatched. The APK workflow's own verification jobs remained enabled.

These checks establish buildability and basic installation, not real-device microphone-concurrency behavior, consent readability across devices, public-policy hosting, or Google Play approval. External tasks above remain outstanding; this report does not declare publication readiness.
