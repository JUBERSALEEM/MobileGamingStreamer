# Manual Build and Install Guide

This guide explains how to build the current app from the
`arena/5d8f3871-mobilegamingstreamer` branch and install it on an
Android phone. No programming tools are needed — only a GitHub account
with access to the repository and a phone browser.

> Note: a standard full run of **Android CI and APK Release** builds,
> verifies, and uploads an APK; on a manual dispatch it may attach that APK
> to an already-existing `v<version>` release, but it does not create a new
> tag/release. There are explicit publication paths: the legacy
> `apk_only` + `publish_apk` inputs in this workflow, and the separate
> `.github/workflows/android-prerelease-publish.yml` workflow (which consumes
> a successful exact-source build artifact). Do not enable publication unless
> it is specifically intended. See `docs/PHASE10_ANDROID_INTEGRATION.md` for
> the current candidate's verification status.

## 1. Open the repository's Actions tab

1. In your browser, open
   `https://github.com/JUBERSALEEM/MobileGamingStreamer`.
2. Tap the **Actions** tab at the top.

## 2. Select the workflow

1. In the left sidebar under **Actions**, tap
   **Android CI and APK Release**.
2. You will see past runs of this workflow.

## 3. Select the branch

1. Tap the **Run workflow** button (top right, above the run list).
2. Open the **Use workflow from: Branch** dropdown.
3. Select **`arena/5d8f3871-mobilegamingstreamer`**.
4. Double-check the branch name — builds from any other branch are a
   different app state. Confirm the run summary's source commit before
   treating its APK as the candidate under test.

## 4. Select the build variant

1. Open the **variant** dropdown.
2. Choose **`release`** to update the normal app
   (`com.jubersaleem.mobilegamingstreamer`).
3. Choose **`debug`** only if you explicitly want the separate debug
   app (`...mobilegamingstreamer.debug`, version `0.5.80-debug`) —
   it installs **alongside** the normal app, never as an update.

## 5. Start the run

1. Tap the green **Run workflow** button.
2. A new run appears at the top of the list within seconds.

## 6. Monitor the build

1. Tap the new run to open it.
2. Wait for both jobs to finish (often 10–20 minutes; the emulator job has a 40-minute limit):
   - **release-build**: tests, lint, APK build, and APK verification.
   - **Install and launch verification (emulator)**: installs the APK
     on an Android emulator and launches it (manual runs only).
3. Green check marks mean success. A red/cancelled mark means something
   failed or timed out — open that job and read its annotations. The release-build
   job may still have produced a verified APK, but the overall run is not green
   and emulator launch must not be claimed as passed.

## 7. Download the APK artifact

1. On the finished run page, scroll to the **Artifacts** section.
2. Download **`MobileGamingStreamer-Arena-release.apk`**
   (or `...-debug.apk` for a debug run). GitHub delivers artifacts as
   a `.zip` file — that is normal.
3. Unzip the downloaded file to get the APK inside, e.g.
   `MobileGamingStreamer-0.5.80-release.apk`.
4. (Optional) The `...-bundle` artifact contains the same APK plus a
   checksum, build info, and install notes.

## 8. Verify the APK before installing

On the run page, open the **Summary** and confirm:

- Source branch is `arena/5d8f3871-mobilegamingstreamer`.
- The commit SHA matches the change you want.
- App version / version code are what you expect.
- The **Packaging attestation** section shows apksigner passed,
  zipalign passed, and the expected package name.
- The **Emulator install verification** section (manual runs) shows
  install Success and a running launch.

## 9. Install it on Android

1. Copy the APK to the phone (download it directly in the phone's
   browser, or transfer it over USB).
2. Open the APK file on the phone.
3. If Android asks, allow the browser/files app to **install unknown
   apps** (one-time permission).
4. Confirm the install prompt.

## 10. Common installation errors

| Message | Meaning | What to check |
|---|---|---|
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The installed app was signed with a different certificate. | Install this build only over apps from the same build lineage (same pinned signing key). Check the cert SHA-256 in the run summary. |
| `INSTALL_FAILED_VERSION_DOWNGRADE` | The APK's version code is lower than the installed app's. | Compare version codes in the summary; never install an older build over a newer one. |
| `INSTALL_FAILED_NO_MATCHING_ABIS` | The APK has no native libraries for the phone's CPU. | Check "native ABIs" in the summary; the universal APK must list `arm64-v8a` for modern phones. |
| `INSTALL_PARSE_FAILED_*` / `INSTALL_FAILED_INVALID_APK` | The APK file is corrupt or incomplete. | Re-download the artifact, verify its SHA-256 against the summary, and do not rename APK ↔ AAB. |
| App not installed (no code) | Usually a signature or version conflict, or a corrupt download. | Re-check the three rows above in order. |

Never "fix" an install error by changing the package name or by
uninstalling reflexively — first compare the summary's package,
version, and certificate against the installed app.

## 11. Verify the installed version

1. On the phone, open **Settings → Apps** and find the app.
2. Confirm the version matches the run summary
   (e.g. `0.5.80`, or `0.5.80-debug` for the debug app).
3. Open the app once to confirm it launches.

## GitHub mobile app notes

- The GitHub mobile app is good for **monitoring** runs and reading
  the summary.
- If your GitHub app does not show the **Run workflow** button or the
  branch/variant pickers, switch to the phone's browser and open
  `github.com/JUBERSALEEM/MobileGamingStreamer/actions` there
  (request the desktop site if a control is missing). Starting the
  build and picking its branch always work from the browser route.
