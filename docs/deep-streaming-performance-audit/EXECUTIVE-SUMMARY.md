# Deep streaming performance audit — active engineering investigation

Status: PARTIAL — reproduced capture-boundary repair verified in automated Android/native tests; original Samsung incident equivalence and physical performance acceptance remain PENDING. The full mission is NOT accepted as complete.

Starting identity: branch `arena/335c0c6e-mobilegamingstreamer`, clean HEAD `446340c0bcc566c7da5feba15a63866a4ac5d1e9`, fetched remote identical. No user changes discarded. Prior candidate source10ea1b0 remains immutable; new source must get its own APK verification.

## Confirmed so far
1. Recorded 0.5.75/0.5.76 capture engine blobs are identical. No defensible first phone-regression commit yet. The user-reported known-good build is not a measured baseline captured by this agent.
2. Every applied unequal resize used to renew the ten-second fresh-frame deadline, even with no intervening acquisition. A stream of size changes can therefore postpone capture failure indefinitely. Fixed with an EGL-owner freshness deadline; three deterministic regression tests, unchanged ten-second interval. This is NOT the cause of missing Android producer frames.
3. Capture-after-resize is terminal by policy. Automatic transport recovery counts cannot prove attempted capture recovery. Diagnostics now state this explicitly.
4. Earlier CI47108410077 did not execute real MediaProjection startup tests. New candidate adds those plus repeated real VD/SurfaceTexture resizing. Existing tests/assertions retained.

## Severity order
P0 unresolved: reproduce original no-frame-after-resize on exact phone binary; identify callback/acquisition/producer boundary. P1 corrected: repeated resize could renew watchdog indefinitely. P1 verification: real projection path absent from latest candidate CI test selection. P1 pending: physical GPU/CPU/heat/pacing/AV/endurance evidence. No broad reversion, timeout inflation, quality reduction or consent reuse implemented.

See other documents for scope-specific evidence and outstanding gates. Hardware unavailable here; user-facing physical test guide does not imply hardware tests were performed.

## Final verified software checkpoint

Source **2d2dcb8591e34625362bd8024e6982d36b2fed9b**, CI **47132165079 SUCCESS**. Corrected lost pending-buffer notification across resize, separated draining from post-resize freshness, and prevented repeated resize from postponing/starving the unchanged ten-second deadline. Expanded native coverage includes24 real orientation transitions across static and moving capture sources. Native7PASS/0FAIL/3hardware-capacity assumption skips; app2780/0/0/0,scene231/0/0/0,RTMP67/0/0/0,chat80/0/0,lintPASS. Local focused107PASS and pipeline214PASS are separate, overlapping evidence.

[Download exact candidate artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47132165079/artifacts/15739775419). SHA256 `c9618c24902f805050ae00f471f4cc6845bc9689787d3967f798b8918d61dde3`. See DELIVERY-STATUS.md for immutable identity, signing, limitations and reconciliation.

The known-good engine already contained the pending-flag discard. This is a latent lifecycle hazard, not proof that recent EGL optimizations introduced the original phone failure. No indiscriminate rollback. CPU/GPU/thermal/AV/receiver/endurance measurements remain unavailable without physical sessions. No30/60/1440p60 sustained profile certified. Earlier failed tests and expectation corrections remain in the detailed ledgers.
