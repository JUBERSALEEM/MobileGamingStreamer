# HUD screenshots, pastel surfaces and media Stretch

Implementation checkpoint (not an APK delivery or visual acceptance claim).

- Launcher bubble and public compact dashboard no longer use FLAG_SECURE, in real sessions as well as synthetic previews. Viewers, likes, total views and elapsed time continue to use existing real metrics; no synthetic production values added.
- Expanded controls/setup window remains FLAG_SECURE. Screenshot-visible overlays can also appear in Entire screen MediaProjection captures: this is Android's shared capture policy, not a separate screenshot-only API. The Advanced settings disclosure explains hiding the HUD for clean captures.
- Screen Stretch remains sampling-only, preserving independent scene boxes. Image/media Stretch once again expands an assigned third; stage media Stretch explicitly covers the frame. Arbitrary freehand placements and locks remain authoritative. Two regression tests added.
- Shared Clay, Glass and Neu renderers and Settings brush roles support saved diagonal, horizontal, vertical and reversed directions. Appearance adds a saved, bounded pastel plate richness control; neutral light plates are tinted without recolouring semantic action/status fills or dark-mode ink.
- Existing material identities, compact geometry and real auth/service/telemetry wiring preserved. This is a shared styling foundation, NOT completion of the requested page-by-page screenshot match. Scene-engine-native screens, floating Android-view gradient styling and a full visual review of every page remain outstanding.

Local checks: 117 Python tests passed; 669 Kotlin files checked, no duplicate imports; upstream manifest 49 exact / 16 documented adaptations passed; git diff --check passed. New Kotlin tests require Android CI; no local Android SDK/Gradle available. Prior candidate run 46986056630 still in progress at checkpoint (Run Android lint). No new APK distributed.
