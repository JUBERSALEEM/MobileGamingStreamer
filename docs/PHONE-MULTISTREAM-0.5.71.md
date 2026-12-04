# Multistream correction — 0.5.71 (82)

[Download MobileGamingStreamer-0.5.71-debug.apk](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.71-debug.814/MobileGamingStreamer-0.5.71-debug.apk)

Package `com.jubersaleem.mobilegamingstreamer.debug`;87437628bytes. Install over your existing debug app without uninstalling/resetting its settings. Do not start capture simultaneously in the ordinary release app.

SHA256 `b909ec69a024ca7be5b51f1ce884c1fc2a16973a91813abbcd0aaf02d807915d`

Source `909f576052655a8f5d172e1d17e6a9e90fdef55b`; same pinned development certificate as0.5.70.

## What was corrected

Comparison with0.5.62 identified full-output software Canvas rasterization and texture uploads added to the independent-output renderer. These are removed in favour of hardwareCanvas GPU buffers sampled by OES, while retaining the Scene compositor and features. A separate scheduler regression lost an output's fresh-frame notification if it arrived just before a deadline; freshness now survives until presentation. No hidden resolution/bitrate/FPS changes, screen-only bypass, Scene removal or independent-cap increase.

Verification-only compilation/tests/lint passed **before** APK packaging. Final app2694/Scene220/RTMP67unit tests and21emulator instrumentation tests passed, including the new actual hardwareCanvas/OES boundary at both1440porientations with output resize/retirement. Physical S25Ultra moving-game/dual-codec/receiver performance is still **NOT VERIFIED** by those tests. Capture-side bitmap copying remains; this is not a claim of fullyzero-copy0.5.62architecture.

## Focused phone check

1. Keep the saved destination profiles and Scene assignments that showed the problem. Do not lower quality for this check. Confirm0.5.71in the app.
2. Run the same moving game/Scene with one destination briefly, then the failing multistream configuration. For independent outputs include landscape+portrait at the exact chosen quality/FPS. Also repeat the previously failing same-orientation combination if that was affected. Preserve screen/photo/text/animated sources—do not switch to a blankscreen-only test as a substitute.
3. Watch both receivers separately for judder, black/glittering frames, freezes and audio continuity. Configured60fps or a LIVEbadge does not prove60fresh decoded frames. If possible note whether the game itself slows or only the receivers do.
4. If it still glitches: Diagnostics→Start recording, reproduce for60–90seconds with visibly moving content, Stop→Save/ShareJSON. Record the two exact profiles/orientations, Scene sources, phone orientation and approximate event time. NoPC/ADBneeded. Do not share keys, private ingestURLs, private pixels or account screenshots.
5. Capture/source5s+30srates, newSCENE_LATCH, successfulEGLpresentation, encodedvideo and successfulRTMPvideo writes describe different boundaries. Successfulvideo packet rate includes codecconfiguration packets and is not receiverframeFPS. Receiver smoothness and lip-sync remain separate observations.

Source comparison, controlled300→600presentation regression, exact build verification and remaining risks: `docs/MULTISTREAM-0562-CROSS-COMPARISON.md`.
