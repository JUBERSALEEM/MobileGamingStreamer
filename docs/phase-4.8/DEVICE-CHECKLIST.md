# Galaxy S25 Ultra physical acceptance — PENDING

No personal-device access was available to the agent. These checks remain PENDING until the owner reports results. No temperature/FPS/heat improvement is claimed from emulator results.

1. Install the exact artifact matching reported SHA/version/source. Preserve previous known-good APK and settings; debug and production packages differ. Start/stop twice, inspect crash/startup behavior.
2. Grant Android capture/microphone consent normally. Capture actual game edges with default Stretch and independent landscape/portrait scenes; verify overlays/media/animations/transitions/blur and local preview.
3. Test1080p60; test higher supported profiles only if device admission accepts exact requested settings. Confirm actual encoded dimensions/rate and receiver frame pacing, not just requestedFPS/aggregatebitrate. Unavailable receiver metrics are unavailable, not zero or success.
4. Verify mic, permitted game audio and supported teammate audio paths separately; check A/V lip/action sync initially and at15/30/60min. No universal teammate/concurrent-mic promise.
5. Run paired baseline/candidate sessions under comparable game/settings/network/brightness/ambient/power conditions. Observe15min warm-up,30–60min endurance, thermal progression, game responsiveness and recovery. Record OS thermal status separately from measured temperature. Do not override thermal safety.
6. Minimize/restore game, rotate/resize, turn screen off/on only where supported. Confirm genuinely fresh video and audio after interruptions, not retained static frames reportedLIVE.
7. Disconnect/reconnect network. Confirm bounded recovery, monotonic audio/video timestamps and no stale-frame burst; no chat/API polling policy change.
8. Test two incompatible profiles; test two identical destinations plus a third incompatible profile. Confirm actual codec group count, settings per destination and separate sockets/reconnect/counters.
9. Deliberately reject/disconnect one destination. Confirm healthy destinations, preview and capture continue; retire the original group-leader destination while a compatible follower stays active. Restart sessions and check for codec/EGL/capture leaks.
10. Collect only consented, bounded redacted diagnostics. Do not publish stream keys, endpoints or private game/media data. Report exact APK source/hash, scenario, elapsed duration, observations and any failures. No PC/ADB is assumed or required from the owner.
