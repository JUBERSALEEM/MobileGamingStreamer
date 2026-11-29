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
- Android APK validation is being dispatched through GitHub Actions for version 0.5.50/code 61. No physical receiver or phone testing is claimed.
- The checkout arrived with the earlier implementation represented by a dirty tree against base e1dc6cb. A safety stash preserved that tree. Comparison against the published branch isolated the eight-file repair delta; the same branch was fast-forwarded to 5a7a271 and that delta reapplied without resetting or discarding changes. The repair and version bump are being committed for an installable CI build; previous CI does not validate this repair.
- Studio vertical-key association with the actual Direct event remains manual and unverified. Excluding a key is not proof of same-event binding. Metadata-driven creation of a different event still requires Studio configuration for that actual event.

## Phone acceptance

Use genuinely distinct horizontal and vertical keys. In Studio inspect the actual event Direct provisions, configure its vertical Encoder feed with the saved second key before live, then start. Expect local transport readiness first and authenticated lifecycle=live separately. Verify both video formats at the receiver. If verification fails, capture the redacted lifecycle/ingest error, not a key. RECHECK is an explicit bounded status retry after correcting the issue, not a promise that an unrelated event will become live.
