# Mobile Gaming Streamer 0.5.66 (77)

**Published:** signed release-variant APK, GitHub pre-release `v0.5.66-release.788`.

[Download APK directly](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.66-release.788/MobileGamingStreamer-0.5.66-release.apk) · [Release and changelog](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/tag/v0.5.66-release.788)

## Identity

- File: `MobileGamingStreamer-0.5.66-release.apk`
- Size: **61,465,334 bytes**
- Package: `com.jubersaleem.mobilegamingstreamer`
- Version: **0.5.66**, versionCode **77**
- Source: `6e033d6db42b769ab1a5f6c1a3d7acf4b1bf722c`
- Signing certificate SHA-256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`
- APK SHA-256: `6ff45cf15398a8fad448730552e794886af263369405b4054c4a7dad3d67d534`

The release asset's GitHub-reported SHA-256 matches the build packaging attestation. The publisher reused the verified APK; it did not rebuild it. The tag resolves to the exact source above. The APK uses the repository's pinned development signing identity, retaining that install lineage—not a new signing key.

## Safe replacement work

- The existing Neu renderer/palette and shared controls were rewritten in place; there is no screenshot overlay or second activity disguising the old UI.
- Main UI and floating views now call one `resolveStudioPalette` implementation. The old floating lavender fallback was replaced, with a saved-palette/material/light-dark parity regression.
- Removed the unused former top bar/build badge and obsolete hard-coded Neu colour/brush swatches. Shared role-based rendering replaces those paths.
- Raised switch rows and green borderless Neu switches now follow the supplied reference pattern. Preserve actual switch semantics and callbacks.
- Included the preceding compact Neu typography, divided diagnostics, intrinsic telemetry widths, white raised selections, blue recessed dock state, top overflow, scene selection and sequential-video fixes.
- Saved themes, media, scene assignments, authentication, capture/audio, publication routing and permissions were not wiped. Original reference/design images remain outside the release APK and were not added as illustrative app assets.

Full changes: [CHANGELOG.md](../CHANGELOG.md), section `0.5.66-dev (77)`.

## Passed release gates

[Build run 46704114876](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46704114876):

- Full application/reference unit tests and real native Compose render suites, including 14 Neu reference views.
- Debug application and instrumentation APK compilation for compositor probes.
- Application/reference Android lint and executed-test verification.
- Release APK assembly, pinned certificate verification, zipalign and packaging attestation.
- 16 KB ELF checks for packaged 64-bit libraries; normal four-ABI packaging retained.
- API 34 emulator installation, launch and process-alive checks.
- **20 passed instrumentation/compositor tests**, including the existing real emulator projection/pixel probes and incident-storage checks.

[Publisher run 46707702097](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46707702097) passed source SHA, successful source-run and executed-test checks, then published this exact APK.

Native evidence: `audit/ui-render-review/SOURCE.txt` and the `reference_neu_ice_*.png` files. Local source audits also pass: 99 Python tests, 613 Kotlin files with no duplicate imports, provenance and release-readiness checks.

## Limits

This is a **pre-release test build**, not a production-ready or physical-phone acceptance claim. Emulator probes are not Samsung/device, real receiver, dual-output soak, thermal or sustained 60fps certification. Exact whole-screen pixel identity is not asserted: Mobile Gaming Streamer retains its real navigation, supported mode names, honest telemetry and controls rather than copying fictional HDR/2K guarantees or Aethercast branding.

Install only over an app signed with the same pinned identity. Do not uninstall merely to bypass an update-signature conflict without first preserving local data. The GitHub asset is the durable download; no APK binary was committed to Git.
