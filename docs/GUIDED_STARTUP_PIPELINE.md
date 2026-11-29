# Guided startup pipeline upgrade

## Configuration chain

The startup popup now has explicit Platforms → Broadcast info → Orientation → Resolution → Frame rate → Video bitrate → Picture & audio → Verify plan stages. Back navigation preserves saved choices. Flat ARC controls and two-column wrapping prevent narrow bitrate targets from being squeezed into one row; reused embedded editors receive a glass rather than clay material. Publication review and real Android consent remain separate mandatory steps. Configuration steps do not time out or impersonate permission dialogs.

Only selected destinations receive video controls. Each card names its platform/output and displays saved and device-selected orientation, resolution/dimensions, FPS and bitrate. Fields save through the existing destination-profile persistence action, without a second unsaved draft. Required YouTube dual-feed geometry remains locked. Adaptive selection and routing use the same selector, device evidence and cached read-only hardware probe as startup; advertised support is not runtime concurrency verification.

## Metadata

- YouTube Direct: reviewed title, description and visibility go to provisioning. Reuse requires an eligible event with matching title/description/visibility and auto-start behaviour when reviewed metadata is supplied. Otherwise a new event is created; an unrelated existing event is not modified. This can consume additional quota. The legacy caller contract remains compatible.
- Tags remain explicitly local-only. No new tag-publication API is claimed.
- Generic RTMP does not publish this metadata. Set it in the receiving platform's dashboard.

Review content includes every named selected video plan, requested/saved profiles, framing, metadata, picture processing and selection mode. Changing these while consent review is open requires a refreshed confirmation.

## Evidence and limitations

The service clears its initial encoder report on a new handoff. The report is read only for the matching existing startup attempt. Shared-encoder readback uses the profile that successfully passed prepareVideo (including fallbacks), with initial bitrate target. Independent readback is recorded only after the engine's all-or-stop start returns success. No keys/endpoints are included.

Independent encoding currently supports Standard picture processing only; the guide and publication gate explicitly refuse Enhanced/Custom on that route. Shared grading still uses the existing fail-safe filter path; the encoder report does not claim filter attachment, receiver verification or constant bitrate. Runtime adaptation/manual changes may alter bitrate after preparation.

Local validation: 2,396 pure-JVM harness tests passed, including new metadata matching/transmission, guide navigation, consent detail and profile readback tests. 79 Python checks passed; duplicate imports and diff whitespace checks passed. The harness does not compile Compose/Android service code. Two production-popup Compose interaction tests cover Back/Next and destination-scoped FPS saving; their execution requires Android CI. Full Android CI, visual layout/IME/small-landscape inspection and physical-device/receiver validation are separate acceptance requirements; previous version CI is not evidence for this change.
