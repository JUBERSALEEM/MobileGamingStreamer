# 0.5.72 native GPU test candidate — phone installation

[Download APK](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.72-debug.818/MobileGamingStreamer-0.5.72-debug.apk)

- Version: 0.5.72-debug, code83; package `com.jubersaleem.mobilegamingstreamer.debug`.
- Exact built source: `d4cbe1de72135a8f5f3c38e7d3c1d9f81c328eb5`.
- SHA-256: `74f1735cc5670ac45996bb20afbb9ad76ff363f64b048dcc33e7ddec1dabfeae`.
- Existing pinned development signing lineage retained. Install over matching signed debug build.
- Verification-only46927740543; build46928745575/run818; publisher46930594921: PASS.
- 2702 app/222 Scene/67 transport unit cases; 22 native emulator cases: PASS.

The screen path is VirtualDisplay → OES → GL Scene composition → encoder (or the
shared encoder library's native input). No broadcast screen RGBA reader/copy or
HWUI Scene-post/latch queue. Images/widgets/media keep their providers and cached
uploads. Original Scene plans still control crop/fit/rotation and layer order;
transitions and capture blur use GPU targets. Live monitor is a native GPU surface.
No configured output resolution/FPS downgrade is included.

## S25 Ultra acceptance — no PC/ADB required

1. Keep exactly the same game/moving content, network, device display settings,
   requested resolution, 60 FPS target, orientation and destinations for the
   0.5.62 comparison and this candidate. Record those conditions.
2. Test one landscape output, one portrait output, then both simultaneously.
   Check moving gameplay at the receiver, not only the app's preview or LIVE badge.
3. Check Scene image/widget/video animation, crops/rotation, scene transitions,
   capture rotation and the local monitor while broadcasting.
4. Enable the existing opt-in diagnostics while reproducing; use in-app export/share.
   Never share stream keys, endpoint URLs, account tokens or private capture pixels.
   Capture/render/submitted/encoded/socket-delivered rates are different quantities;
   repeats and queued packets are not proof of fresh decoded receiver pictures.
5. Sustain multi-destination playback for 20–30 minutes. Stop one output and check
   that the other keeps moving. Separately fail/reconnect one destination and check
   the sibling. Note receiver freezes, intervals, dropped/withheld frames, queue growth
   and heat. Preserve reported measurements as measurements, missing data as missing.

Native tests verified changing GPU pictures, not a physical encoder/receiver FPS.
All physical stage rates, 0.5.62 A/B and sustained receiver/stop-failure gates remain
**NOT VERIFIED** until actual on-phone testing. Do not call the regression fixed yet.
