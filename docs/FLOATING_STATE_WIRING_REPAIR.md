# Floating-state delivery repair — 0.5.44 code 54

## Scope and evidence

The user reports a functioning live/API session and small floating monitor, while the expanded card remains CONNECTING/waiting. The supplied static screenshot shows an idle application READY badge alongside a failed COMPLETE transition. These are different signals: neither the screenshot nor a green packaging run proves the state of an authenticated YouTube live session.

Source tracing found the compact monitor and expanded card already share one FloatingControlService receiver; the expanded card is not supposed to authenticate or start another stats client. Adding another OAuth/API poller to that card would duplicate work and not repair status delivery.

## Concrete defects addressed

1. **Partial status messages cleared full state.** MainActivity sends provisioning phase patches using ACTION_STATUS without stats, session timestamp, or live-confirmed extras. The overlay treated every event as a complete snapshot, assigning missing fields false/-1/0. It now identifies service snapshots by the service's always-present session-wall-start extra. Startup patches update startup display only before confirmation and never erase transport/API readings. A fresh live service snapshot also prevents Activity provisioning updates from overwriting its persisted lifecycle.
2. **Expanded header had no refresh fallback.** The card's one-second ticker refreshed metric cells only, while the status label depended on receiving broadcasts. Opening the card also did not reload its state. The expanded card now rehydrates status, metrics, and footer from the same saved service snapshot on opening and each visible tick. It does not issue another API request.
3. **Independent-output heartbeat checked the wrong owner.** Although the independent-output path scheduled sessionHeartbeat, the runnable only continued when `display` (the single-output encoder) existed. It now runs for activeDualEngine too.
4. **Observer mutated service truth.** An overlay refresh that considered a heartbeat older than eight seconds stale wrote KEY_ACTIVE=false back to the service preferences. Observers no longer write that service-owned state. They may display a stale-session warning but cannot invalidate a running session.
5. **Replaced verifiers could publish late results.** Verification workers now check their own thread identity against the currently registered worker before publishing and after lifecycle reads. The worker reference is volatile. A retired verifier cannot normally resume into the new worker's shared stop flag and publish STARTING over its result.
6. **Cached rejected auth token was reused.** A lifecycle read rejected as an auth failure now invalidates the cached token before the next attempt, rather than repeating the same cached token across the verification deadline.
7. **Hidden API failure details.** Waiting detail now includes exact broadcast lifecycle, monitor setting, ingest state/read failure, and transition result. The expanded connection text explicitly separates transport, YouTube lifecycle/API detail, and age of the last successful stats read.
8. **Completion failure shown in screenshot.** Completion now reads lifecycle before every attempt. Scheduled created/ready broadcasts do not get an invalid COMPLETE request; already complete/revoked states are idempotent. In-progress/unknown lifecycle is retried, not guessed. Completion results are generation-scoped and posted on the main looper so a prior session cannot overwrite a later started session.

## Interaction scope

The expanded card now uses a short scale/fade popup entry, respects Android's disabled-animation setting, and retains explicit non-touch-modal window flags. No full-screen scrim is added. Separate Stream/Chat/Setup tabs and the persisted merged layout remain. An exact reference-animation match is not claimed: the attached screenshot is static and does not show the floating popup or its motion.

## Verification and limits

Added a Robolectric behavioral regression that delivers a full confirmed-LIVE snapshot with 17 concurrent viewers to the real overlay receiver, then an incomplete Activity STARTING patch. Confirmation, active state, viewer reading, and LIVE header must remain intact. Added completion policy tests for scheduled/on-air/ended/transitional/unknown lifecycle and structural ordering/session-generation guards.

Run 46171495499 executed 2439 tests; one unrelated lexical source guard failed because diagnostic word `blocked` contains `locked`. The diagnostic now says `deferred`; no test was disabled or relaxed. The behavioral receiver test was not among the failures.

Corrected APK-only run: [46171873954](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46171873954), source `b75de75bdfb107720437ea43b06eb1df5871c07a`, **completed successfully on attempt 2**. Attempt 1 hit a Maven download failure for the existing Robolectric Android 15 fixture in SceneStudio tests; retry used unchanged source and passed unit tests, lint, executed-tests gate, release assembly, signature/alignment checks and emulator install/launch/10-second liveness. No tests were skipped to obtain success. No auxiliary CI/publication workflow was dispatched. The earlier code-53 run from the interrupted turn was superseded/cancelled.

## Deliverable

- Version **0.5.44 (54)**, APK **59,016,718 bytes**.
- [APK artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46171873954/artifacts/15274016835), unzip to install `MobileGamingStreamer-0.5.44-release.apk` (GitHub authentication may be needed).
- SHA-256: `94a04332112d1a06638405134cc82ecb5e6b0109e27546a2ccb09b3be4d7e151`.
- Certificate unchanged: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.
- No release publication or replacement of the older code-51 published asset. Artifact-only delivery per the APK-workflow-only instruction.

## Device checks to distinguish remaining failures

Open the full card during an already-live session, collapse/reopen, and wait through a stats interval: the header must follow the same persisted snapshot as the compact monitor. A startup patch must not clear its real count or LIVE flag. Rotate while streaming independent output; the service heartbeat must remain fresh. If a true API problem remains, the card now exposes broadcast lifecycle, ingest result, transition error and stats-read age separately from transport state rather than only a generic waiting line.

Real-device OAuth/ingest and popup behavior remain acceptance checks. Passing the receiver regression proves the reproduced event-delivery defect is fixed; it does not prove every device symptom has the same cause or that a real YouTube session has been observed by this environment.
