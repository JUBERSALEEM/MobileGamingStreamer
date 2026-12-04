# 0.5.67 (78) — scene-broadcast fixes APK

- Built source: b947a367f30af7c14b398113431e57bd2f274595, branch arena/335c0c6e-mobilegamingstreamer.
- Build/tests/lint/signature/packaging and emulator install/launch: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46809230117 — success.
- Publisher (publishes same artifact without rebuilding): https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46810889286 — success.
- Direct APK: https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.67-release.797/MobileGamingStreamer-0.5.67-release.apk
- Release: https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/tag/v0.5.67-release.797
- APK size: 61,547,258 bytes.
- APK SHA-256: dec721825308034a066a72239c9d9988790275749bb6b55d6617dc5879aff8a7
- Signing certificate SHA-256: 9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b (existing pinned lineage).

Includes scene broadcast bulk-copy/layout guard, independent blur caches, hardware Canvas preference, static texture reuse, independent animated-source pacing, capture FPS/keyframe fixes, exact quality selections and redesigned Scenes home. See CHANGELOG.md and SCENE-BROADCAST-STUTTER-FOLLOWUP.md.

Release-variant prerelease test APK, not a physical-device acceptance certificate. Sustained phone/receiver FPS, thermal behaviour and live ingest need physical verification. GitHub hosts the verified APK; no binary is committed to source.
