# YouTube key selection and repeated confirmation repair

## Report

The supplied 0.5.49 screenshot shows duplicate-key refusal for YouTube and YouTube vertical. A separate connection-failure message is visible behind the popup; a screenshot cannot establish that message's attempt identity or its network cause.

## Confirmed source defects repaired

1. Direct provisioning selected the first idle profile-compatible liveStream without excluding keys reserved by selected manual/vertical outputs. YouTube can list the saved Studio vertical key first. The later duplicate-key preflight correctly stopped the session, but the allocator should not have selected that key.
   - Snapshot the other selected YouTube keys before the provisioning worker starts.
   - Exclude them from idle-stream reuse. If no eligible stream remains, use the existing create-stream path.
   - Retain duplicate-key preflight. Never print excluded keys or include them in diagnostics.
2. Viewer statistics polling restarted LIVE verification after its deadline. That repeatedly renewed the bounded window and could produce recurring waiting states.
   - Stats polling no longer starts verification.
   - The real floating panel now has an explicit RECHECK YOUTUBE LIVE action. A running verifier cannot be reset by repeated taps. A stopped encoder or unready dual feeds cannot bypass readiness with that action.
   - Existing automatic connection recovery and two-tap stop remain intact. Recheck is an API-status retry, not a socket/MediaProjection reconnect.
3. The Stream page still advertised the old abbreviated setup chain. Its text now agrees with the guide.

## Validation and boundaries

- Pure JVM harness: **2,397 passed, 0 failed** after the provisioning/service/floating repair. Kotlin JUnit stub import/array limitations were handled in ignored scratch files, not by weakening repository tests.
- All Python source-contract scripts passed, including three new ingestion reservation / no-auto-renewal / floating-action checks.
- Duplicate import check: 468 Kotlin files, zero duplicates.
- Android APK validation passed through GitHub Actions for version 0.5.50/code 61. No physical receiver or phone testing is claimed.
- The checkout arrived with the earlier implementation represented by a dirty tree against base e1dc6cb. A safety stash preserved that tree. Comparison against the published branch isolated the eight-file repair delta; the same branch was fast-forwarded to 5a7a271 and that delta reapplied without resetting or discarding changes. The repair and version bump were committed and pushed for the installable CI build recorded below.
- Studio vertical-key association with the actual Direct event remains manual and unverified. Excluding a key is not proof of same-event binding. Metadata-driven creation of a different event still requires Studio configuration for that actual event.

## Phone acceptance

Use genuinely distinct horizontal and vertical keys. In Studio inspect the actual event Direct provisions, configure its vertical Encoder feed with the saved second key before live, then start. Expect local transport readiness first and authenticated lifecycle=live separately. Verify both video formats at the receiver. If verification fails, capture the redacted lifecycle/ingest error, not a key. RECHECK is an explicit bounded status retry after correcting the issue, not a promise that an unrelated event will become live.

## Installable build evidence

- Code commit: `6f9d6d307d69f2989dd1a805331ac5813df758d5`.
- Version: **0.5.50 / code 61** (including the in-app badge).
- [Workflow 46248111918](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46248111918): **success** for both `release-build` and `Install and launch verification (emulator)`.
- Android unit/UI tests, lint, release APK packaging/signing checks and emulator installation/launch passed. No physical S25 or receiver test is inferred.
- [APK download artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46248111918/artifacts/15305054156): `MobileGamingStreamer-Arena-release.apk` ZIP. Extract and install the enclosed `MobileGamingStreamer-0.5.50-release.apk`.
- Sandbox artifact download failed at the external blob endpoint; use the GitHub artifact link. No local attachment or public-release publication is claimed.
- Earlier readiness attempts were superseded after correcting the required `0.5.50-dev` changelog heading and the in-app build badge. The successful run above validates the final code, not those intermediate attempts.
