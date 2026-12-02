# Multistream setup — code-traced support, fixes and verification limits

## What is supported in source

There is no separate service or OAuth link required for generic RTMP multistream. The Stream page's selection consists of YouTube Direct plus multiple custom RTMP destination IDs. A saved platform's name is a label; transport is RTMP/RTMPS with that destination's own server and key. Connecting a chat account is not a substitute for configuring RTMP publishing credentials.

Traced flow:

1. `CustomDestinations.kt`: LiveSelection, key-free destination records, readiness gate and orderedOutputs (YouTube Direct first, then selected custom IDs).
2. `MainActivity.kt`: selected outputs, independent vault slots, per-destination profiles, consent flow and v2 endpoint/profile handoff.
3. `DestinationRouting.kt`: groups by `DualOutputPlan.sameRendering`, including effective codec/video/audio settings and scaling/crop. One group routes every destination to SHARED_ENCODER. Multiple groups route each destination independently, bounded to two destinations by MAX_INDEPENDENT_PIPELINES.
4. `RtmpBroadcastService.kt`: consumes the v2 plan and chooses shared MultiRtmpStream or independent pipelines. Existing refusal/error/reconnect status remains authoritative; a plan is not a successful connection.
5. `MultiRtmpStream.kt`: one video/audio encoder feeding primary, secondary and additional RtmpClient transports; encoded packets are sent to each separate client. No cloud relay/transcoding backend is supplied by the app.

Thus same-output fan-out IS implemented, but authenticated receiver/device success has NOT been established for this patch. Eight custom destination records plus the optional Direct row are the storage/UI limit, not a performance promise. Network upload is per destination even with one encoder. Different-profile sessions are limited to TWO destinations, not eight distinct encoders. Provider resolution/FPS/bitrate/eligibility restrictions still apply.

## Issues found and changes

- Stream's Add dialog had blank fields and no platform presets, although Settings had preset chips. Both now start with a visible Twitch preset, allow choosing another platform and retain editable URL fields. Existing saved URLs are not migrated/overwritten.
- Fixed defaults: Twitch, YouTube manual-key RTMPS and Facebook Live RTMPS. Defaults are configuration shortcuts, not a live endpoint health/authorization certificate. The user should follow their platform dashboard if it supplies a different server.
- Removed hard-coded TikTok and Kick account/region/session hosts. Kick, TikTok, Instagram and Custom remain selectable generic forms but require the provider-issued server AND key. Instagram/TikTok availability in the form does not grant Live Producer/RTMP account access.
- Added manual YouTube key mode distinct from YouTube Direct OAuth provisioning. Do not send Direct and manual-key outputs to the same ingest/key; existing duplicate/ingest-conflict preflight still applies.
- Choosing another platform clears entered key text. In Stream's edit form, selecting a new preset requires a replacement key rather than silently retaining a previous platform's vault key. Ordinary edits with no preset switch retain the existing key when blank.
- Add & Enable previously only saved the record. Successful additions now persist the destination AND updated GO LIVE selection together, after secure key storage. A failed preferences save does not update UI selection and attempts cleanup of the new vault slot. Settings no longer shows an unconditional success toast; Stream shows the real action result. Saving does not prove connection success.
- Added a visible Multistream heading, selected count and Same output for selected platforms action. It copies the complete first selected output profile into selected profiles only, preserving unselected entries. YouTube Direct is first when selected. Profiles and Custom streaming mode are saved together so an automatic selector does not independently rewrite the matched values. This is a one-time explicit copy, not a permanent link; profiles added/edited later can differ again.
- Matching is blocked while starting/live and while YouTube Dual vertical is enabled. The latter has its own intentional portrait override and second key, so silently claiming same output in that mode would be false. Turn that feature off explicitly if same-output fan-out is desired.
- The consent handoff now revalidates selection, keys and YouTube preparation. An unresolved custom URL is missing, NOT an invitation to use the legacy manual URL. Removed both custom routing and scalar-primary legacy URL substitution. This avoids accidentally sending a selected platform to another endpoint if configuration changes while the picker is open.
- Startup-time selection toggles/additions are refused with an instruction to cancel first. Named routing refusals retire pending consent and provisioned-key ownership rather than leaving phantom startup flags.
- Renamed Settings' Test Port to Check URL Format: it performs validation, not a network handshake.

## Steps for the UPDATED SOURCE (not the existing installed APK)

1. Open Stream. The Multistream / Where to stream section lists configured destinations; its toggles select every output for the next GO LIVE.
2. YouTube Direct: link your Google/YouTube account through Accounts, then toggle YouTube on. Its ingest endpoint is obtained during provisioning, so no manual URL/key is required for Direct.
3. For Twitch/YouTube manual key/Facebook: Add RTMP Destination, choose the platform shortcut (horizontally scroll the choices), check its prefilled server, enter your own key, and save. For Kick/TikTok/Instagram/Custom, paste the server URL AND key from that account's publishing dashboard. Form access alone does not establish platform eligibility.
4. Repeat for each platform. Successfully saved additions are selected automatically. Confirm the intended toggles and selected count on Stream; turn off any unwanted destination. Never share private keys in screenshots.
5. To send the SAME output everywhere, select at least two platforms and press Same output for selected platforms. This copies the first selected platform's full video/audio settings and selects Custom mode. If YouTube Dual vertical is on, turn it off in Video Quality first. Check the displayed output-plan preview says shared encoder for the selected destinations. To keep different outputs, leave profiles separate; at most two destinations can run the independent path.
6. Use Video Quality to set orientation/resolution/FPS/bitrate. Choose settings accepted by ALL selected platforms for shared output. The app does not guarantee every service accepts 1440p or that every phone sustains it. For initial diagnosis, a mutually accepted 720p/30 profile is useful; it is not an imposed default change. If editing one destination after matching, match again when identical output is still intended.
7. Review title/privacy/audio and tap GO LIVE; confirm publication summary. Keep the app foregrounded through YouTube preparation, grant audio permission if requested, then choose One app/Entire screen and confirm in Android's capture picker. No stream can bypass capture consent.
8. Verify each output's actual state and video/audio on EACH receiving platform. Selected/configured/provisioned is not LIVE. Use private test settings where available. Check upload capacity, endpoint/key validity and service eligibility when a destination fails. Manual YouTube or other services may require their own dashboard's final Go Live action depending on their auto-start configuration.
9. STOP ends the session. Adding a destination while already live only selects it for the next GO LIVE; it is not advertised as a verified hot-add feature.

## Verification evidence and remaining gates

- 49 Python source-contract cases passed: setup 9, capture-startup 10, multistream hardening 9, go-live feedback 3, privacy boundaries 9, audio hardening 9.
- Release-readiness source audit passed; 453 Kotlin production/test files scanned with no duplicate imports.
- Added 5 Kotlin SameOutputProfiles tests covering full-profile copying, unselected preservation, shared routing with many matching outputs, invalid selection and independent limit. Updated preset tests to distinguish fixed defaults from account-issued endpoints. These Kotlin tests are NOT compiled/executed in this turn; the local Kotlin/JDK harness binaries are absent.
- No Android build, workflow dispatch, new APK or release was performed. The published 0.5.45 APK does NOT contain these changes. Existing source changes from prior tasks remain preserved.
- Required next evidence: full Android tests/lint/build, preset/form device interaction, key storage failures, same-output versus two-profile routing on device, and real authorized end-to-end video/audio at each receiver. Check provider policy/entitlement with the account owner. An emulator launch is not multistream acceptance.
