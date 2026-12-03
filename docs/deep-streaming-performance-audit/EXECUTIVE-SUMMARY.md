# Deep streaming performance audit — active engineering investigation

Status: IN PROGRESS. This is not a completed phone-root-cause repair or performance acceptance.

Starting identity: branch `arena/335c0c6e-mobilegamingstreamer`, clean HEAD `446340c0bcc566c7da5feba15a63866a4ac5d1e9`, fetched remote identical. No user changes discarded. Prior candidate source10ea1b0 remains immutable; new source must get its own APK verification.

## Confirmed so far
1. Recorded 0.5.75/0.5.76 capture engine blobs are identical. No defensible first phone-regression commit yet. The user-reported known-good build is not a measured baseline captured by this agent.
2. Every applied unequal resize used to renew the ten-second fresh-frame deadline, even with no intervening acquisition. A stream of size changes can therefore postpone capture failure indefinitely. Fixed with an EGL-owner freshness deadline; three deterministic regression tests, unchanged ten-second interval. This is NOT the cause of missing Android producer frames.
3. Capture-after-resize is terminal by policy. Automatic transport recovery counts cannot prove attempted capture recovery. Diagnostics now state this explicitly.
4. Earlier CI47108410077 did not execute real MediaProjection startup tests. New candidate adds those plus repeated real VD/SurfaceTexture resizing. Existing tests/assertions retained.

## Severity order
P0 unresolved: reproduce original no-frame-after-resize on exact phone binary; identify callback/acquisition/producer boundary. P1 corrected: repeated resize could renew watchdog indefinitely. P1 verification: real projection path absent from latest candidate CI test selection. P1 pending: physical GPU/CPU/heat/pacing/AV/endurance evidence. No broad reversion, timeout inflation, quality reduction or consent reuse implemented.

See other documents for scope-specific evidence and outstanding gates. Hardware unavailable here; user-facing physical test guide does not imply hardware tests were performed.
