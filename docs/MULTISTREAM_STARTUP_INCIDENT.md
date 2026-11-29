# 0.5.45 physical-device startup incident

## Evidence and limits

User screenshots: two destinations selected (YouTube landscape 2560x1440 plus custom RTMP portrait 1080x1920), READY and enabled GO LIVE, but Direct detail remains PROVISIONING / broadcast ready / waiting for screen capture consent. Neither screenshot proves the service was dispatched or that either RTMP connection was attempted. Settings account linkage is not confirmation of live ingest. No device logcat or authenticated receiver test was available for this investigation.

Do not describe this as a verified encoder/network failure, invent a server error, or certify successful multistream from the previous emulator smoke run. That run installed/launched an APK; it did not authorize real capture, provision the user's YouTube broadcast or connect both real destinations.

## Defects found and source fixes

- Capture denial/dismissal cleared pending flags but omitted the existing ConsentDenied phase transition, leaving an obsolete YouTube PROVISIONING detail. Apply the terminal transition so retry has a valid starting phase.
- The READY path hid the actual activity status, including capture denial and service-dispatch errors. Render the status even when not starting/active.
- onStart unconditionally restored old service prefs when returning from Android/auth UI, clearing broadcastStarting even while the Activity owned a pending consent/provisioning attempt. Preserve in-memory startup state until handoff/cancel.
- The activity's own phase mirror went through a receiver deriving startup from a message string alone. Retain startup while provisioning, pending consent or awaiting auth rather than presenting READY mid-attempt.
- A background provisioning completion could launch permission UI while the Activity was paused. Defer requests until RESUMED and continue via onPostResume. Guard duplicate permission launches and catch failures with an actionable consent-stage error.
- Late audio-permission results after STOP could open the picker. Ignore results with no remaining startup/reauth owner.
- Late capture results after STOP could enter the separate capture-test fallback. Require an explicit capture-test request; otherwise ignore the stale result. Capture consent is never cached/reused or accepted after cancellation.
- Restoring an orphaned PROVISIONING record after Activity recreation could display waiting forever without an in-memory endpoint/startup token. Show an interrupted-startup failure and require fresh GO LIVE instead.
- A stale provisioning worker could clear a newer attempt's busy flag. Stale generations now return without mutating it.

These defects explain misleading READY/stale provisioning and unsafe lifecycle edges. Without device traces, they do not establish which specific Android picker outcome occurred in the reported attempt.

## Correct startup sequence (code-traced, not receiver/device certified)

1. Select YouTube and the intended saved custom RTMP on **Stream**. Confirm the custom service's exact ingest URL and separate stream key. A connected Google account and saved RTMP fields do not mean a stream is live. Never share the key in a screenshot or bug report.
2. For an initial diagnosis, optionally use 720p/30 on both destinations to separate permission/network issues from simultaneous 2K landscape + portrait hardware load. This is a troubleshooting setting, not a removal or change of the saved defaults. Restore desired profiles after basic acceptance.
3. Tap GO LIVE and accept the publication summary, checking privacy and selected destinations. Public YouTube metadata means the broadcast may be public; use appropriate private test settings/destinations for diagnosis.
4. Keep the app foregrounded through YouTube preparation. Grant audio permission if Android asks; eligible game playback capture also needs RECORD_AUDIO.
5. In Android's screen-sharing picker choose **One app** (then the game/app) or **Entire screen**, and press the system confirmation. YouTube provisioning alone cannot start capture. Do not press Back/Cancel. Accessibility and overlay permission never replace screen-capture consent.
6. The app should progress from preparation to service/encoder startup, then show actual per-output connection state. Confirm BOTH destinations on their receiving services. A READY badge, stored key or provisioned YouTube broadcast is not success. A partial connection must not be treated as full multistream success.
7. If the picker is dismissed, the patched source reports it and returns to a retryable state. If it never opens or sharing fails, capture the displayed error and timestamp. Cancel startup before retrying; do not repeatedly provision broadcasts while waiting.

## Validation performed

10 source-contract tests in scripts/test_capture_startup_handoff.py passed. Existing go-live feedback (3), multistream hardening (9), privacy boundaries (9) and audio noise hardening (9) also passed: 40 source cases. Release-readiness source audit and duplicate-import scan passed. These are structural checks, not Kotlin compilation or physical-device execution. No new workflow dispatch, APK, release or live publication was performed for this fix.

## Required regression acceptance

- Accept Android capture with YouTube only, RTMP only, both matching profiles and both independent profiles. Verify each receiver, not just local badges.
- Deny/dismiss the picker: readable reason, no stale waiting detail, next GO LIVE usable.
- Deny audio permission, return from Settings, retry; no silent READY.
- Provision while briefly backgrounded: no background UI launch; returning foreground requests consent once.
- Cancel before/during permission and then deliver a late result: no stream and no capture-test service starts.
- Rotate/recreate before handoff: no secret endpoint/token resurrection and no perpetual waiting.
- Cancel then retry while the original worker finishes: newer busy state survives.
- Verify service/encoder/network failures remain visible and per-output PARTIAL/LIVE truth is correct.

If a patched build still stops, collect redacted app diagnostics/logcat plus Android/device version and whether the Android picker appeared, was confirmed or dismissed. Those observations determine whether to investigate system activity launch, capture-service startup, codec resource limits or endpoint/network failures next.
