# Privacy Policy Draft — Mobile Gaming Streamer

> **DRAFT / NOT PUBLISHED / NOT LEGAL REVIEW.** Prepared for Phase 07 from inspected source at `edac7aed1975274b1ae240d98eb2bae2b4ce975f` plus the Phase 07 disclosure corrections in this working tree. Do not submit this text as a final policy until the owner completes every `[OWNER ACTION]` item, verifies the exact release artifact and bundled SDKs, and obtains any desired legal review. This document is not a legal opinion and is not evidence of Google Play approval.

**Last updated (draft):** 15 December 2026

## 0. Owner-action placeholders (must be resolved before publication)

| Placeholder | Required owner decision / verification |
|---|---|
| `[OWNER ACTION: legal entity / developer name as shown on the Play Store listing]` | Confirm whether the Play listing uses the individual name "Juber Saleem" already present in `ProductPages.kt` and `docs/privacy-policy.html`, or a registered entity. Play requires the entity/developer named in the listing to appear in the policy (or the app name). |
| `[OWNER ACTION: postal address or other legally required developer contact details]` | Add only if required for the target jurisdictions and Play Console configuration. No address is invented here. |
| `[OWNER ACTION: private privacy contact or inquiry mechanism]` | Provide a non-public channel for privacy requests (e.g. a dedicated contact form or private mail). The current repository issue tracker is public and is not a substitute for a private privacy contact where personal data may be disclosed. |
| `[OWNER ACTION: public, non-geofenced, non-editable HTTPS privacy-policy URL]` | Host the final policy and enter the URL in Play Console → App content → Privacy policy. Public reachability is **NOT VERIFIED** in this workspace. |
| `[OWNER ACTION: confirm final release artifact, SDK list, licence notices and Data Safety answers]` | No AAB/APK was built or merged-manifest inspected locally; see `docs/DATA_SAFETY_EVIDENCE_MATRIX.md` and `docs/PHASE07_GOOGLE_PLAY_POLICY_PRIVACY_READINESS.md`. |
| `[OWNER ACTION: confirm in-app privacy text matches this final policy after release edits]` | In-app text currently lives in `ProductPages.kt` (`PrivacyText`) and is shown via `AppShell.kt` (`"PRIVACY"` page). |

App name: **Mobile Gaming Streamer** (package `com.jubersaleem.mobilegamingstreamer` in the main manifest; the debug variant adds `.debug`). Developer name currently stated in the app and hosted-source HTML: **Juber Saleem**.

This draft describes the inspected development source. It must be re-checked against the exact APK/AAB, merged manifest, resolved dependency graph and Play Console settings before any public release.

## 1. Information the app accesses, generates, uses and shares

All items below are traced to source in `docs/DATA_SAFETY_EVIDENCE_MATRIX.md`. "Optional" means the feature is not required for basic screen streaming and depends on a user choice or a separate Android/settings grant.

1. **Screen or app-window video (core, user-initiated).** Android `MediaProjection` captures only after the Android system screen-sharing consent prompt; on Android 14+ the system picker offers Share One App or Share Entire Screen. The app does not read back which scope was chosen. Captured frames appear in local previews and, when you start a broadcast, are composed and encoded for your selected RTMP/RTMPS destination(s). Source: `capture/CaptureConsent.kt`, `MainActivity.kt` (`launchProjectionConsent`), `capture/RtmpBroadcastService.kt`, `scene-engine` capture classes.

2. **Microphone audio (optional / mode-dependent).** When you choose a microphone-containing audio mode and grant `RECORD_AUDIO`, the app captures microphone input, which may include your voice and nearby sounds. Source: `MainActivity.kt` (`requestProjection`, `microphonePermission`), `capture/RtmpBroadcastService.kt` (audio source preparation).

3. **Internal playback / game audio (optional / mode-dependent).** When you choose GAME or a mixed audio mode, the app requests Android playback capture. Android, the device manufacturer and the source app/game can restrict capture; teammate voice chat is not guaranteed to be included. `RECORD_AUDIO` is requested as an Android prerequisite for this playback-capture path. Source: `MainActivity.kt`, `capture/RtmpBroadcastService.kt`.

4. **Optional scene camera and imported media (optional).** Camera layers use `CAMERA`. Images and videos you select are opened through the specific document/URI access you grant; the app does not request broad external-storage read access. These sources can appear in local scene previews and in composed output sent to your chosen streaming destination. Scene layouts and selected media references are stored locally. Source: `AndroidManifest.xml`, `scene/SceneImageLoader.kt`, `scene/SceneVideoProbe.kt`, `scene/SceneVideoPlayer.kt`, `ScenePrefsStore.kt`, `ReferenceScenes.kt`.

5. **Stream destination address and stream key (core for streaming; key storage optional).** The RTMP/RTMPS server address and stream key you enter are used to connect to the streaming endpoint you selected. If "Remember key securely on this device" (or an equivalent per-destination save option) is enabled, key material is encrypted with AES-256-GCM using a non-exportable Android Keystore key and only the encrypted payload is stored in app-private preferences. If disabled, the saved encrypted value is cleared and the key is not intentionally persisted, though it remains in app memory while needed for the session. The key is sent only to the RTMP/RTMPS destination you configure. Source: `StreamKeyVault.kt`, `MainActivity.kt`, `capture/RtmpBroadcastService.kt`, `destinations/YouTubeIngest.kt`.

6. **Smart Auto upload preflight (optional, user-triggered through GO LIVE).** After destination selection and progression through the GO LIVE startup guide, the app may send at most two 128 KiB blocks of generated, non-content test bytes (256 KiB total per check) to Cloudflare's public speed-test upload endpoint `https://speed.cloudflare.com/__up` over HTTPS on a validated default network, including metered mobile data. Your carrier may count those bytes toward a data allowance or charge for them. The app does not send a stream key, your selected destination URL, an account identifier, screen image or audio. Cloudflare receives the network connection, including its IP address, under its own privacy policy. The result is kept in memory for at most 30 seconds and is a short path estimate, not a measurement of your chosen destination. A skipped, failed, timed-out, unavailable, unvalidated or network-changed check leaves capacity UNKNOWN; each later check may send another bounded sample of up to 256 KiB. Source: `capture/StartupUploadCapacityProbe.kt`, `capture/StartupUploadCapacityPolicy.kt`.

7. **Optional floating controls and overlay (`SYSTEM_ALERT_WINDOW`, optional).** If you grant Display over other apps in Android Settings, the app shows a movable control bubble and panel over other apps. The bubble, dashboard, chat cards and expanded panel may appear in screenshots or entire-screen broadcasts, including chat and titles displayed there. Avoid displaying private content while sharing your screen. The app works without this permission. Source: `AndroidManifest.xml`, `overlay/FloatingControlService.kt`, `overlay/OverlayChatCardsController.kt`, `MainActivity.kt`.

8. **Optional YouTube integration (optional, user-linked).** If you link YouTube, the app uses Google Play services authorization with the `youtube.readonly` and `youtube` scopes. It identifies your channel, creates or reuses and binds broadcasts/ingestion streams, requests LIVE and COMPLETE transitions for your streaming session, reads viewer/view/like counts and live timing, and reads or sends live-chat messages when enabled. Broadcast title, visibility, messages you send and selected broadcast settings are submitted to YouTube. A Public broadcast can be watched by others. Google stores the authorization grant; the app holds access tokens in on-device memory and does not persist them in app preferences or on a developer server. Unlinking revokes the app token through Google's revocation endpoint on a best-effort basis and clears the local cache. Google/YouTube processes this data under its own terms and privacy policy: <https://policies.google.com/privacy>, <https://www.youtube.com/t/terms>, <https://myaccount.google.com/permissions>. Source: `chat/YouTubeChatApi.kt`, `chat/ChatAndroidWiring.kt` (`PlayServicesYouTubeTokens`), `chat/YouTubeChatProvider.kt`, `direct/YouTubeDirectApi.kt`.

9. **Optional Twitch chat (optional, user-linked).** If you link Twitch, the app uses the Twitch device-code flow with `chat:read` and `chat:edit` scopes (and a developer-configured Twitch client ID stored locally) to read and send chat and to show viewer counts. OAuth token bundles are encrypted with an Android Keystore key and stored in app-private preferences. Twitch may process information under its own terms and privacy policy. Source: `chat/TwitchChatApi.kt`, `chat/TwitchChatProvider.kt`, `chat/ChatTokenStore.kt`, `chat/ChatAndroidWiring.kt` (`VaultChatTokenStore`), `StreamKeyVault.kt`.

10. **Optional Accessibility microphone compatibility service (optional, off until enabled in Android Settings).** `MgsMicAccessibilityService` supports a concurrent microphone-capture path while a game uses voice chat. It is not an accessibility tool for people with disabilities (`isAccessibilityTool="false"`). It subscribes to `TYPE_WINDOW_STATE_CHANGED` events but ignores them; `canRetrieveWindowContent="false"`, and it does not read screen text, inspect UI nodes, perform gestures, automate other apps or start a broadcast by itself. Enabling requires a separate in-app disclosure with affirmative acceptance plus manual activation in Android Settings; acceptance version and time are recorded locally and do not grant Android permissions. It remains enabled until you disable it in Android Settings. Source: `AndroidManifest.xml`, `res/xml/mgs_mic_accessibility_service.xml`, `capture/MgsMicAccessibilityService.kt`, `PermissionDisclosures.kt`, `MainActivity.kt`.

11. **Local preferences and scene state.** The app stores interface settings, stream quality/audio preferences, scene layouts, selected media references, chat provider enabled flags, a Twitch client ID, a YouTube API quota ledger, and the Accessibility disclosure acceptance version/time in app-private `SharedPreferences` and app-private files. Source: `ScenePrefsStore.kt`, `AudioStudioStore.kt`, `AdaptiveWorkloadStore.kt`, `capture/RtmpBroadcastService.kt`, `chat/ChatAndroidWiring.kt`, `destinations/YouTubeDualVerticalSettings.kt`, `overlay/FloatingControlService.kt`, `ReferenceScenes.kt`.

12. **Local crash reports, critical stream reports and diagnostic breadcrumbs.** An uncaught-exception handler writes a redacted crash report to app-private preferences for display on next launch, together with a bounded breadcrumb trail; a critical stream incident can also write a redacted local report. These records may include app/device/build information, errors, timestamps and session-operation details. Redaction removes RTMP/HTTP URLs, bearer tokens, credential headers and key/signature/session assignments before storage and again on read. Reports stay on the device unless you choose to copy or share them; there is no automatic upload to a developer backend. Source: `diagnostics/CrashCapture.kt`, `diagnostics/CrashReporter.kt` (`CrashReportFormat`), `ProductPages.kt`.

13. **Optional pipeline diagnostic recording.** Disabled by default. If you tap START DIAGNOSTIC RECORDING on the diagnostics page, the app records numeric stage windows for up to one hour (including while that page is closed), plus app version, package name, device model, Android API level and a SHA-256 hash of the installed APK. It does not record stream keys, destination URLs, chat messages, screen images or audio. SAVE JSON REPORT or SHARE JSON REPORT creates a JSON file in app-private cache and shares it only when you choose through Android's share sheet; the app does not automatically upload diagnostic reports to the developer. Clearing app storage or uninstalling removes the cached file; copies you already save or share are outside the app's control. Source: `diagnostics/PipelineRecording.kt`, `PipelineDiagnosticsCard.kt`, `res/xml/pipeline_report_paths.xml`, `AndroidManifest.xml` (`FileProvider`).

14. **Local audio/device/network status used only on-device.** The app reads audio input device descriptors (`AudioManager.getDevices`), thermal/CPU/performance counters, codec capability lists and active-network capabilities (internet/validated/captive/metered/transport) to drive local quality, audio-routing and Smart Auto decisions. These reads stay on-device; network state is used locally and to decide whether the Cloudflare preflight is eligible. Source: `capture/AdaptiveWorkloadStore.kt`, `capture/ThermalWorkloadMonitor.kt`, `capture/DeviceVitals.kt`, `capture/StartupUploadCapacityProbe.kt`, `MainActivity.kt`.

## 2. How streaming leaves the device

When you start a broadcast, the composed scene (including selected screen, camera or media layers) and selected audio are sent over your network to the RTMP/RTMPS endpoint you configured. That endpoint and the streaming platform may process, relay, record or publish the stream under their own settings and policies. Use RTMPS where your provider supports it; plain RTMP does not encrypt stream traffic in transit. The app shows a pre-stream warning when a plain RTMP destination is selected. Source: `BroadcastConsentText.kt`, `capture/StartupOutputPipeline.kt`, `capture/RtmpBroadcastService.kt`.

Google API, Twitch API and the Cloudflare upload probe use HTTPS with TLS hostname checks. Source: `chat/UrlConnectionTransport.kt`, `chat/TwitchChatProvider.kt`, `capture/StartupUploadCapacityProbe.kt`.

## 3. Developer collection and third parties

This build does not require a Mobile Gaming Streamer account and does not include developer-operated advertising, analytics, a developer crash-upload service, or a developer cloud account backend. The developer does not receive a separate copy of your stream through a Mobile Gaming Streamer server. Your chosen streaming provider receives the broadcast; Google/YouTube, Twitch and Cloudflare receive the specific interactions described in section 1 under their own policies.

Identified third-party services/destinations actually integrated in source: user-configured RTMP/RTMPS endpoints; Google Play services / YouTube Data API v3 (`www.googleapis.com`, `oauth2.googleapis.com`); Twitch identity and Helix API (`id.twitch.tv`, `api.twitch.tv`); Cloudflare speed-test upload (`speed.cloudflare.com`). Library dependencies include AndroidX/Compose, Google Play services auth, gRPC/protobuf-lite, and the in-repo RootEncoder/RTMP adaptation. Complete transitive SDK data practices and licence notices for the exact release artifact remain `[OWNER ACTION: verify resolved dependency graph and SDK notices]`.

## 4. Permissions and why they are requested

| Manifest / system capability | Purpose | Necessity |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | RTMP/RTMPS stream, YouTube/Twitch chat APIs, Cloudflare upload preflight and local network validation | Necessary for streaming; Cloudflare probe is GO LIVE–triggered |
| `RECORD_AUDIO` | Microphone capture and Android playback-capture eligibility | Necessary only for audio-capture modes |
| `CAMERA` (`android.hardware.camera.any` not required) | Optional camera scene layers | Optional |
| `MediaProjection` consent (`createScreenCaptureIntent`) | Screen/app video and eligible playback audio after system prompt | Necessary for a broadcast |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `FOREGROUND_SERVICE_MICROPHONE`, `FOREGROUND_SERVICE_CAMERA` | Keep an explicitly started broadcast/capture running with a user-visible notification; microphone/camera types only for selected inputs | Necessary for active capture; conditional on inputs |
| `POST_NOTIFICATIONS` | Ongoing broadcast/capture notification and Stop control on Android 13+ | User-visible control |
| `SYSTEM_ALERT_WINDOW` ("Display over other apps") | Optional floating controls; requested via Android Settings | Optional; app works without it |
| `MODIFY_AUDIO_SETTINGS` | Local speaker-volume control for stream audio monitor | Necessary for that control |
| Accessibility Service (optional, user-enabled in Android Settings) | Concurrent microphone compatibility path; no content retrieval or automation | Optional; off by default |
| `${applicationId}.permission.INTERNAL_CONTROL` (signature protection) | Authenticate legacy dynamic broadcasts on Android 10–12 | Internal security |

## 5. Sharing, retention and deletion

- **Audiovisual content** is sent to the destination you choose. That provider controls its retention, access, publication and deletion practices. The app does not operate a separate stream archive or developer analytics backend in this build.
- **Local preferences, scenes, encrypted credentials and diagnostics** remain in app-private storage or app-private cache until cleared by the app, Android data clearing, or uninstall. No fixed developer-side retention period is promised because no developer-side storage of this data is present in the inspected source; provider-side retention is governed by each provider.
- **Settings → Privacy Policy → CLEAR LOCAL CRASH HISTORY** deletes saved local crash reports, critical stream reports and diagnostic breadcrumbs without changing accounts, stream keys or streaming settings. New diagnostic events may be recorded as you continue using the app; this does not erase Android system logs or copies you already shared. Source: `ProductPages.kt`, `CrashCapture.kt` (`clearLocalHistory`), `MainActivity.kt`.
- **Turning off "Remember key securely"** clears the saved encrypted stream key; unlinking YouTube/Twitch clears the local authorization/cache and stops the chat connection, and YouTube unlinking makes a best-effort server-side revocation call (which can fail offline). Source: `MainActivity.kt`, `chat/ChatAndroidWiring.kt`.
- **Uninstalling the app** removes its app-private data, subject to Android behaviour. Removing local app data does not delete a broadcast or recording already held by YouTube, Twitch or your chosen streaming destination.

`[OWNER ACTION: confirm whether any future server-side storage, account creation or data retention is added; update this section, the Play Data Safety form and the hosted policy together if so.]`

## 6. Security

Keep your stream key confidential; anyone who obtains it may be able to broadcast to your channel. Preferred secure local storage uses Android Keystore-backed AES-256-GCM encryption, but it does not protect a key from someone who can use your unlocked device or the running app. Prefer RTMPS where available; plain RTMP is not encrypted in transit. Avoid showing passwords, personal data or other people's information on screen or in voice chat while broadcasting. Source: `StreamKeyVault.kt`, `BroadcastConsentText.kt`, `ProductPages.kt`.

## 7. Children

This app is not designed specifically for children. Parents and guardians should supervise minors' streaming, microphone use and sharing of personal information. `[OWNER ACTION: confirm target audience and content rating declarations in Play Console.]`

## 8. Your choices

You can stop capture from the app, floating controls or the Android notification; decline or revoke microphone, camera, notification, overlay and Accessibility permissions in Android settings; disable optional YouTube/Twitch integrations in Settings → Accounts & Integrations or revoke access in your Google/Twitch account settings; turn off secure stream-key remembrance; clear local crash history; or uninstall the app. Disabling the Accessibility service does not remove already-created broadcasts or recordings at destination providers.

## 9. Changes to this policy

This policy will be updated when app functionality, dependencies, destinations or data practices change. Before public distribution, the exact release artifact, bundled SDKs, open-source notices, in-app text, hosted URL and Google Play Data safety declarations must be reviewed together. Creator: `[OWNER ACTION: assign policy owner and review cadence]`.

## 10. Contact

Developer / privacy contact: `[OWNER ACTION: insert private privacy contact or inquiry mechanism]`.
Support: `[OWNER ACTION: insert intended support channel]`.
The current repository issue tracker (`https://github.com/JUBERSALEEM/MobileGamingStreamer/issues`) is public; do not post stream keys, tokens or personal data there.

Provider references: Google Privacy Policy <https://policies.google.com/privacy>; YouTube Terms <https://www.youtube.com/t/terms>; Google Account third-party access <https://myaccount.google.com/permissions>. Provider-side removal and deletion are separate from clearing local app data.
