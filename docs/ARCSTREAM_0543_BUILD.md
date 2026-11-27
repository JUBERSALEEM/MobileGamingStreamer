# ARCSTREAM 0.5.43 UI-review prerelease

- Version: 0.5.43 / versionCode 50
- Built source: 5b37d28c4e7529abe4e0882ade36da708b903074
- CI: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46032388646
- Prerelease: https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/tag/v0.5.43
- Package ID/signing identity retained for in-place updates.

Verified: production and test compilation; 2331 tests; Android lint; four genuine Compose screenshot captures; APK signing and alignment; API 34 emulator install, launch and process liveness after 10 seconds.

The removed multi-theme tests were retired with their implementations, not silently skipped. Functional capture/streaming/scene/account-policy suites remain active. UI-source contract tests were migrated to new presentation locations and new Compose callback/screenshot tests were added.

See UI_REWRITE_BACKUP/REWRITE_PROGRESS.md for explicit limitations. This is a visual-review build, not physical-device streaming acceptance or a complete assertion of UI/gesture parity.
