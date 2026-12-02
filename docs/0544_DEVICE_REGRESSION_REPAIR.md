# 0.5.44 physical-device regression repair (version code 52)

The code-51 release's green JVM/lint/emulator packaging did not cover the reported physical-device foreground-service timeout or authenticated ingest. It is not acceptance evidence for those paths.

## Findings and repairs

- `ACTION_START` now synchronously promotes with a minimal notification before entering `startBroadcast`. Previously the STOP latch, capture-owner veto, teardown, URL validation and chat binding all ran first. Promotion errors produce an explicit permission/start failure rather than proceeding to projection initialization. The original consent-based mediaProjection/microphone foreground types remain; no permission bypass is introduced.
- Independent-output startup returned without invoking `startDirectControlPlane`. That omitted the viewer/like/video stats worker even when the transport was live. It now starts that worker and the session heartbeat. Stats remain API readings, never guessed counters.
- LIVE verification now reads lifecycle first, reads the exact bound stream's ingestion status, and only requests transitions when ingestion is active. A monitor-enabled `ready` broadcast requests `testing`; `testing` requests `live`. Transitional states are polled without repeat writes. Retry opportunities continue for the full verification deadline rather than stopping after five early LIVE requests.
- Verification reads now reserve and settle quota; control ledger read/modify/write operations are synchronized across the verifier and transition/stats-related workers.
- Normal stats cycles can restart expired verification. Only a new `liveBroadcasts.list` lifecycle of `live` confirms LIVE; a video's historical actualStartTime does not.
- The expanded focusable overlay explicitly sets `FLAG_NOT_TOUCH_MODAL`, preserving chat keyboard input while allowing touches outside its bounds to reach the game. Width/height and position fit the display, including rotation, rather than leaving a 520dp panel at y=250dp in landscape.
- Historical Stream/Chat/Setup organization from the older floating implementation is restored without replacing the entire service. A persisted layout button selects separate tabs or a merged scroll panel; the compact merged metrics pill and bubble remain available.
- Auxiliary Development CI and Android Emulator workflows are now manual-only. Only `android-build.yml` is dispatched for this repair; its own tests/lint/packaging/install jobs remain enabled. No publication workflow is run.

## Verification

New tests exercise monitor-enabled testing/live sequencing, direct LIVE with monitor disabled, inactive ingestion, transitional/terminal/unknown states, and exact-bound-stream status parsing. The foreground structural guard now checks promotion ordering at the command dispatcher and disallows chat/release work in the minimal promotion helper.

Source audits and duplicate-import checks passed before build dispatch. APK workflow [46168007288](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46168007288) built commit `e7e2230f6c9ccf04e46465e9ba2dd24c4571e598` and completed successfully. Unit tests, lint, executed-tests gate, release assembly, signing/zipalign and the same workflow’s emulator install/launch/10-second process-alive checks passed. No auxiliary or publication workflow was dispatched.

- APK: `MobileGamingStreamer-0.5.44-release.apk`, version code **52**, **59,000,334 bytes**.
- Artifact: [MobileGamingStreamer-Arena-release.apk](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46168007288/artifacts/15272810885) (GitHub sign-in may be required; unzip for APK).
- SHA-256: `014621fc37d4ad88c41bd48b0c5ab9febd1396d726f08252b233316df4e783c7`.
- Certificate unchanged: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.
- Build warning: one DEX still has 65,325 method references, near the per-DEX limit; packaging succeeds.

GitHub reports the artifact uploaded, and the emulator job downloaded and installed it. Downloading the artifact into this sandbox failed at GitHub’s external blob-storage host (outbound network restriction), so no independently downloaded local copy or report-count total is claimed. The workflow artifact above is the delivery; the older published code-51 release was not replaced.

## Required device acceptance

On the affected device, cancel during provisioning/consent and immediately retry GO LIVE; verify no foreground timeout. Test a reused monitor-enabled broadcast and a new broadcast; verify YouTube Studio reaches LIVE and the overlay follows API confirmation. Open each floating layout over a landscape game; touches outside its actual bounds must reach the game, and chat keyboard entry must still work. Confirm viewer/like values after an API poll and exercise a delayed-ingestion recovery after the initial verification timeout.

An emulator launch cannot prove OAuth channel eligibility, actual YouTube ingestion, viewer/chat API access, OEM touch behavior, or mediaProjection cancellation races. Those remain physical-device acceptance checks.
