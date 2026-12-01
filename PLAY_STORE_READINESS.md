# Google Play publication gates — Mobile Gaming Streamer 0.5.44

Microphone fan-noise source upgrade and required listening matrix: [audio hardening](docs/AUDIO_NOISE_HARDENING.md). Implemented but **not built or device-validated**; the build hold remains.


Updated 25 November 2026. **Not a publication certificate.** Current code audit and implementation ledger: [docs/PLAY_PUBLISH_AUDIT.md](docs/PLAY_PUBLISH_AUDIT.md). No new Android build is authorized until the implementation phases are applied and reviewed. Previous APK verification does not verify the current edits.

Device steps and multistream pass/fail criteria: [docs/PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md](docs/PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md).

## Feature-preserving implementation scope

Keep screen/app streaming, microphone/game audio and concurrency support, optional Accessibility microphone path, floating controls, scenes/media, YouTube Direct/chat, Twitch and custom RTMP destinations. Do not remove core functionality simply to simplify a declaration. Preserve the current UI layout except targeted consent/privacy controls.

Source declares minSdk 29, compile/targetSdk 36, mediaProjection/microphone foreground service types, runtime microphone and notification permissions, optional overlays and a content-retrieval-disabled Accessibility service. SDK numbers are source facts, not evidence that every Android 16 behavior or current Console rule has been satisfied.

## Release gates and responsible party

| Gate | Required evidence | Status |
|---|---|---|
| Source hardening | Internal IPC protection, TLS identity, diagnostic minimization, unlink lifecycle, media boundaries, regression sources | Applied/in review; see audit ledger |
| Android regression gate | Compile, full enabled unit/UI suites, lint, executed-tests gate, APK assembly and install identity | HOLD until code phases complete; not run for current edits |
| Feature acceptance | Real supported devices/OEMs: capture consent/revoke, screen/app mode, notifications/STOP, floating controls, mic/game/voice concurrency, provider auth/link/disconnect, thermal/long sessions | Required; emulator launch is insufficient |
| Native compatibility | Inspect exact release APK/AAB and every packaged native library for required 16 KB alignment/compatibility; exercise 16 KB device image | Unverified; dependency version alone is insufficient |
| Accessibility declaration | Actual non-accessibility-tool use case, prominent disclosure/accept/decline, reviewer demonstration video; do not claim disability assistance | Owner/platform review; approval not guaranteed |
| Foreground service declarations | mediaProjection and microphone use descriptions, user impact and stoppability, demonstration videos | Owner/Console task |
| OAuth / YouTube | Production Android package/signing identity registration, consent/scopes verification as applicable, privacy URL and YouTube API compliance, quota accuracy | Owner/Cloud/Google review plus authenticated device tests |
| Data safety | Classify the exact artifact, SDKs and user-directed destinations under current form definitions/exemptions; include screen/audio, chat/account metadata and diagnostics as applicable | Owner attestation; not automatically “no collection” because no developer server |
| Privacy policy | Host docs/privacy-policy.html at a public non-login HTTPS URL, verify reachability, supply a real private privacy/support contact and matching developer identity | Not verified; do not invent email/contact details |
| Credentials / signing | Protected production upload identity and Play App Signing; do not ship public debug key as release identity | **Deferred by owner**; release currently uses development signing |
| Play artifact | Correctly signed Android App Bundle and versionCode accepted by Console | **AAB deferred by owner**; an internal APK is not a Play upload substitute |
| Listing / legal | Accurate assets, content rating, ads/target audience/countries declarations, licensed third-party material, non-affiliation, SDK/license notices | Owner completion and review required |
| Account/data controls | Explain third-party unlink/revocation separately from deletion of Google/Twitch accounts or provider recordings; confirm whether developer account creation exists in final artifact | No developer-operated account service observed; re-evaluate if changed |

## Explicit safety limits

- RTMP without TLS remains supported for compatibility. It is not encrypted in transit; prefer RTMPS and retain the pre-stream warning.
- Accessibility microphone concurrency is policy-sensitive. Consent does not itself guarantee Play approval or work on every OEM/game.
- Removing a saved key, disconnecting an account or clearing local crash history does not delete copies/recordings already held by a destination provider.
- Revocation is best effort and can fail offline. Users can also remove access in their Google/Twitch account settings. Rapid reconnect during remote revocation needs authenticated device acceptance.
- Do not publish or dispatch unrelated workflows merely to make this checklist appear complete.

## References

- FGS and protected-content policy: https://support.google.com/googleplay/android-developer/answer/16559646
- Accessibility declarations/disclosures: https://support.google.com/googleplay/android-developer/answer/10964491
- Signing: https://developer.android.com/studio/publish/app-signing
- Native 16 KB guidance: https://developer.android.com/guide/practices/page-sizes

Consult the current official policy and the actual Console forms at submission. Repository documentation is not evidence that a form has been submitted or approved.
