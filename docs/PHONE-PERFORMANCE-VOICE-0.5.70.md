# Phone-only performance, voice and continuous-chat check — 0.5.70

[Download MobileGamingStreamer-0.5.70-debug.apk](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.70-debug.812/MobileGamingStreamer-0.5.70-debug.apk)

Version0.5.70-debug/code81; package `com.jubersaleem.mobilegamingstreamer.debug`; size87437628bytes.

SHA256: `023a6e2c319fd11f51319f3c4ee32e8adc7502a9d374617cedbc7d806414e307`

Built source: `dcaf219bb0daa9870d3e105c1950b2c5e7c35eb1`. Same pinned development certificate as0.5.69. Install over the existing debug app without uninstalling; do not run capture in the ordinary release app simultaneously.

## What is new

- YouTube chat is received continuously using the official streaming API. Incoming messages do not each trigger a message-list request. A single owner supplies all app/floating chat surfaces. Normal OAuth renewal/reconnections can open a new billable connection, resuming from the last page token. Outgoing messages still cost quota. No automatic expensive polling fallback.
- Dashboard views/viewers/likes use one combined request every5minutes by default;10minutes saver, manual option retained. Values are cached between refreshes, not real-time estimates. Missing values must remain unknown, not zero. These metrics cannot be obtained from the continuous chat stream.
- Voice focus defaultsON in Audio Studio. It requests platform echo/noise suppression when supported and limits rumble/automatic boost. Turning itOFF retains the acoustic teammate-preserving speaker profile. **Stop and restart the stream after changing this option** to rebuild microphone hardware effects. It can suppress teammate voices coming acoustically from the phone speaker. It does not promise perfect human-voice separation or remove all room echo.
- Video resolution/bitrate/FPS choices, Scene features, independent2/shared3limits and audio clocks are preserved. A120Hz screen is not a guarantee of120fps Android capture or continuous60fps under thermal load. Excess capture callbacks were already gated before expensive copying.

## Short checks before a long broadcast

1. Keep your existing exact1440×2560@60profile. Use a moving game/Scene for15–30minutes. Compare game responsiveness, outgoing/receiver movement and phone thermal/battery behaviour under comparable brightness, charging, case and network conditions. Do not infer improvement just because the UI is less busy.
2. For a diagnostic segment, Start recording in Diagnostics, reproduce a moving game, then moving Scene/animation and one portrait↔landscape change. Stop recording and Save/ShareJSON. Diagnostics are opt-in and may add measurement work. Do not share keys, account data, private audio/video or unredacted screenshots.
3. In Audio Studio confirm nativeAEC/NS reports actual attachment, rather than assuming the phone supports them. Speak quietly and normally with theAC/fan on; pause, then speak again. Listen on the receiver for clipped beginnings/endings, pumping, echo, hiss and game clarity. Repeat with headphones and, if needed, Voice focusOFF; restart after changing it. Headphones help avoid acoustic speaker feedback.
4. Receive several messages from another account. Check app chat and floating chat show them without waiting20seconds or duplicating them. Send a reply. Temporarily disable/restore network; chat should reconnect/resume without duplicating the displayed history. Stream audio/video should remain independent of chat errors.
5. Watch statistics for at least6minutes: they should update at the reduced cadence, not spend a new API request on every pill redraw. An absent viewer count is not zero. Manual refreshes consume additional units.

## 24-hour quota and soak

- Normal automatic combined stats:288requests/units in24hours; saver144. The existing400unit stats guardrail remains, so excessive manual refreshes may pause stats independently of RTMP.
- Each continuous-chat connection request costs5units; pushed messages do not each spend5. For example,27connection openings≈135units, not21600units from20second polling. This is an illustration, not a guarantee of server connection duration.
- Add stream setup/discovery/control, identity lookup, reconnect attempts and20units for each outgoing chat message. Google's10000units/day is shared by the APIproject, potentially including other devices/users. The phone ledger is a guardrail/estimate, not CloudConsole authority. Default Pacific-midnight reset semantics remain.
- After the short checks, run a longer session with consecutive bounded diagnostic exports when investigating an issue. Record time of API errors, quota estimate, message gaps, receiver A/V markers and thermal changes. A24hour physical stream and real Google gRPC/OAuth/network interoperability have **not** been run here.

Android compilation/unit tests/lint/signing/packaging and emulator20compositor tests passed. SyntheticPCM and JVM timing tests do not prove actualS25Ultra echo cancellation, lower temperature, constant60fps, receiver quality or24hour endurance. Report any regression before replacing a known-good broadcasting setup.
