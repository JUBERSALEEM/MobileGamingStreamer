# Device and publication acceptance — actionable test plan

Microphone fan-noise source upgrade and required listening matrix: [audio hardening](AUDIO_NOISE_HARDENING.md). Implemented but **not built or device-validated**; the build hold remains.


Updated 25 November 2026. **Execution status: NOT RUN for the current hardening patch.** This is a test plan, not fabricated device evidence. Do not publish on the strength of source checks. The no-build hold remains until the open implementation/review phases are completed. Signing/AAB are still deferred by the owner.

## What changed in code

- Independent outputs start with media suspended and require a keyframe after connection. AAC sample rate comes from the engine and is declared before RTMP connect.
- Audio uses a pipeline snapshot and each output receives independent buffer cursor/BufferInfo objects. RootEncoder 2.8.1 copies packet bytes into each sender queue; no second microphone capture was added.
- CONNECTED without actual sent video has a deadline, including reconnect handshakes. Merely reconnecting cannot reset the retry budget. Late timeout/media races resolve under the state lock.
- Rendering failures no longer silently leave outputs reporting LIVE. Terminal output surfaces retire on the render owner thread, not a caller's EGL context; codec/socket shutdown is off the healthy renderer's thread.
- Teardown waits for the render owner to exit and detach before EGL destruction. A setup timeout is no longer mistaken for proof that its worker exited. A hung vendor EGL operation may still delay background teardown; stress-test this, never claim a timeout can safely destroy an in-use context.
- Shared-encoder outputs #3+ replay cached video/audio configuration on registration, serialized against encoder metadata callbacks. Matching-profile sessions still use one encoder; different profiles still use the independent-output path. No silent profile downgrade was added.
- Accessibility explicitly declares isAccessibilityTool=false; optional microphone-concurrency functionality is retained.
- Future APK packaging checks 16 KB ZIP/ELF alignment and emits NATIVE_PAGES.json with exact APK hash, source SHA and every native binary's ABI/size/hash. This does not execute a 16 KB device test or resolve SDK licenses.

## Equipment and safe setup

Use the actual Galaxy S25 Ultra (or the owner's primary phone), plus supported Android API29/31/34/35/36 coverage where available. Record the device model, Android version/security patch, app versionCode, APK SHA-256 and signing lineage for every run. Do not uninstall over real saved data unless intentionally testing a clean install; uninstall clears local settings.

Use private/unlisted test broadcasts initially, test accounts/endpoints, and no private screen notifications. The app's normal Public default is unchanged; explicitly change visibility for the test. Use separate receiver/player devices and headphones to avoid feedback. Never post full RTMP URLs, stream keys, access tokens or private chat in bug reports.

For every row below record PASS / FAIL / NOT RUN, actual observations, timestamps, and a redacted screenshot or receiver log. An unchecked row is not PASS.

## A. Multistream acceptance matrix

| ID | Steps | Required result |
|---|---|---|
| M01 baseline | Stream to each destination individually for 5 minutes, using the same profiles intended for multistream. Test YouTube Direct and custom/Twitch RTMP separately. | Receiver has moving video and selected audio; app STOP works; no crash. Establishes endpoint/device baseline before blaming multistream. |
| M02 same-profile pair | Select two destinations with matching resolution/orientation/FPS/placement. Run 15 minutes. | Both receivers get the selected profile and audible audio. Stop ends both. One capture consent flow; no unexplained second projection. |
| M03 independent pair | Use different profiles: e.g. landscape 2560×1440@30 and portrait 1080×1920@30, if the phone advertises both as supported. Move a labeled scene with an obvious clock/grid. | Receiver-reported resolution/orientation/FPS match EACH configured output; crop/fit is correct; neither duplicates the other's layout. Both must send media before the app reports the complete session live. Unsupported combinations refuse clearly rather than silently downscale. |
| M04 different FPS | Repeat independent pair with 60 FPS vs 30 FPS only if supported. | Per-receiver measured cadence is approximately its requested rate, not the phone's 120 Hz display cadence. Record actual receiver counts and dropped frames; do not infer success from app settings. |
| M05 late shared outputs | With three or more matching-profile destinations configured through supported UI, exercise output #3+ attachment. Repeat at least 5 times. | Every receiver gets decodable video and correct AAC audio from initial attachment; no permanently silent/no-header output. If the UI/device does not support this count, mark NOT APPLICABLE with the stated limit rather than claiming it was tested. |
| M06 startup refusal | Use a wrong key/unreachable destination in a selected set before startup. | No false all-live status or silent omission. Independent startup rolls back if any selected output cannot go live. App tells which destination failed without showing its key. Verify actual shared-path behavior and record it separately. |
| M07 isolated outage | Once BOTH outputs are live, block only one test receiver/server connection for 10–30 seconds, then restore it. Do not disable the whole phone network for this case. | Healthy destination keeps delivering audio/video. Failed output alone shows reconnecting, restores with decodable video/audio/keyframe and correct profile; no extra capture permission prompt. |
| M08 no-media reconnect | With a controllable RTMP test server, accept a publish/reconnect but prevent usable outgoing media progress. | The output must not remain CONNECTED indefinitely. A connection/media deadline consumes a bounded retry attempt; handshakes without media do not reset the budget. Healthy sibling remains live. Requires a fault-injection server; NOT RUN without one. |
| M09 permanent failure | After both are live, make one endpoint permanently refuse authorization. | That destination fails clearly rather than retrying forever; the healthy destination remains live. Its audio/video should not freeze while the failed encoder/socket retires. |
| M10 global outage | Once live, disable network for 30–60 seconds; restore it. | Per-output states reflect the outage and bounded recovery/failure. No frozen false all-live status, runaway memory or app crash. Restart is available if budgets expire. |
| M11 static screen | Stream an unmoving screen for 2 minutes, then animate it again. | Both receivers remain decodable with progressing timestamps; animation resumes without a burst of stale video or reconnect requirement. |
| M12 stop/race stress | Start/stop 20 times, including Stop during connecting and during reconnect. Use app, floating panel and notification stop separately. | No resumed stream after Stop, stale notification, camera/mic/projection indicator, orphaned audio, EGL crash or accumulated encoder sessions. Next valid start works. Record any slow teardown. |
| M13 projection revoke | During independent streaming, stop screen sharing through Android. Repeat app-window and full-screen capture where supported. | Independent session stops clearly; no continued frame capture without fresh Android consent. Shared continuity path must stop producing screen frames and show its actual interruption/reauthorization state; do not assume its audio policy is identical. Deny reauthorization and verify no new capture. |
| M14 sustained load | Run chosen supported pair for at least 60 minutes, preferably a full normal gaming session. Record phone temperature, battery, process memory and per-receiver media stats every 10 minutes. | No crash, unbounded growth, persistent A/V drift or falsely healthy frozen feed. If thermally unsustainable, lower the user's chosen profile and retest; do not invent capability or hide downgrades. |

### Audio submatrix (repeat M02 and M03)

Test game-only, mic-focused and balanced modes; mic mute, overall stream mute and game/speaker volume independently. Say a count while tapping a visual counter to assess lip sync on BOTH receivers at start, after 15 minutes and after recovery. Use the microphone with in-game voice chat ON/OFF, Accessibility ON/OFF (including decline), headset/Bluetooth connect/disconnect and an incoming audio interruption. Deny/revoke RECORD_AUDIO and disable Accessibility while running. Required: the intended mode is truthful, no unexplained silence/duplication/echo, and an error/recovery path rather than a crash. Game playback capture depends on the game/OEM; capture-protected audio must not be bypassed. Record actual behavior, not an assumed universal pass.

## B. Privacy, permissions and device lifecycle

1. Fresh install: decline every optional disclosure/permission. App remains usable for permitted features and does not silently enable Accessibility, mic or overlay.
2. Accept microphone compatibility disclosure once, open Android settings, back out without enabling: no false enabled state. Disable later from settings and retest the UI gate.
3. Notification denied on Android13+: confirm a visible in-app/floating stop path and Android's foreground-service controls; do not claim denial suppresses Android's own running-service UI.
4. Large fonts, landscape, smaller phone: read the whole consent, accept/decline and privacy deletion confirmation without clipped/hidden actions.
5. Unlink YouTube/Twitch while chat is loading; repeat while OAuth/device authorization is pending; relink a different account. Old responses/messages/identity must not return. Repeat with network unavailable. Server-side revocation may fail offline; app must not claim remote deletion succeeded.
6. Clear local crash history while idle and while streaming. It must not clear stream keys/accounts/scenes or stop the broadcast. Old pending report must disappear; new events may be recorded. Copies already shared and Android logs are outside this control.
7. On API29–32, use a separate test app signed with a DIFFERENT key to send matching status/control broadcasts. They must not start/stop/change the app's stream state. A shell broadcast is not a substitute for a different-UID app test. On API33+ repeat NOT_EXPORTED checks.
8. With a controlled TLS endpoint/certificate mismatch, confirm Twitch hostname validation rejects the connection; valid Twitch service remains usable. Do not install a trust-bypass into the production app to run this test.
9. Revoke a picked media URI/move/delete its document. Scene degrades clearly without crashing or fetching a remote URL. Check very wide/tall images and malformed video.
10. Lock screen, background/foreground, remove overlay permission, rotate and recreate the activity while streaming. Confirm the intended session/STOP state and no ghost overlay. Protected FLAG_SECURE surfaces must not be circumvented.

## C. Exact native-library compatibility

After a permitted build, use the **same APK bytes** as device installation:

```sh
python3 scripts/verify_native_pages.py path/to/app.apk
# Using the Android SDK build-tools binary:
zipalign -c -P 16 4 path/to/app.apk
adb shell getconf PAGE_SIZE
```

The last command must print `16384` for the 16 KB runtime test (a normal 4096-byte phone does NOT prove this). Install/launch that APK on a 16 KB Android environment, stream, exercise scene media and audio modes, stop/restart and inspect linker/logcat failures. Keep NATIVE_PAGES.json from the support bundle. Its artifact SHA-256 must match the installed APK. If there are no packaged native libraries, record that exact inventory result; still test framework/SDK runtime paths. Do not assert RootEncoder compatibility solely from its version or one passing alignment parser.

## D. Play / OAuth declaration packet (owner action; not code-generated approval)

- **Accessibility:** declare a non-accessibility-tool service. Show the optional microphone-concurrency use, prominent in-app disclosure, affirmative accept and decline, Android enabling/disabling and resulting behavior. State content retrieval=false and no screen-text inspection/gestures/game automation. Approval remains Google's decision; no false disability-assistance claim.
- **Foreground services:** mediaProjection and microphone; show user initiation, Android consent, ongoing notification, user-visible benefit and Stop/revoke. Include each required Console demonstration.
- **OAuth:** register the FINAL production package/signing identity in the Cloud project, review requested YouTube scopes and verification requirements, test with a permitted non-owner account, supply the real hosted privacy URL and follow YouTube API terms/quota requirements. Do not paste tokens, signing secrets or credentials into evidence files/chat.
- **Data safety:** use the final SDK/artifact inventory. Assess user-directed screen/audio transmission, account/chat/statistics, local diagnostics and any applicable exemptions under the actual form definitions. No developer backend does not automatically mean every answer is “no collection”.
- **Privacy hosting:** publish `docs/privacy-policy.html` as a public HTTPS, no-login page and verify on an incognito browser/another network. Verify links and identity, and supply a REAL private support/privacy contact. The current public issue tracker is not a private channel for sensitive requests. No email has been invented.
- **Hosting access observation:** the session's GitHub Pages API request returned HTTP403 “Resource not accessible by integration”. Hosting status was therefore not verified or changed. This is a permission limit, not proof the public page is offline.
- **Store/legal:** honest compatibility claims, content rating/target audience, licensed artwork/SDK notices and test credentials/instructions for reviewers through the proper private Console mechanism.
- **Production artifact:** release signing and AAB remain deferred under the earlier owner scope. These are still real publication blockers, not optional Play requirements.

## Result record to send back

For each failed case send: test ID, model/Android/API, versionCode + APK hash, selected profiles/audio mode, timestamp, expected vs actual, whether each receiver still had video/audio, redacted diagnostic report and reproduction steps. Do NOT include stream keys or OAuth tokens. Keep account/private reviewer details out of the public repository.

**Approval rule:** source review + all relevant automated tests + passing device matrix + exact-artifact compatibility + completed owner/platform gates. No single green source script, emulator launch or one working receiver is sufficient.
