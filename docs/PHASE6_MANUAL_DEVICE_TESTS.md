# Phase 6 — manual device test instructions

Target device: **Samsung Galaxy S25 Ultra** (Android 15).

Everything below is **NOT VERIFIED**. No physical device was available in
this environment, so nothing in this document has been executed and no
result is claimed. The automated checks that *were* run are listed at the
end; they establish that the code compiles, installs, launches and passes
its unit and instrumented suites — **not** that a stream works.

Read the whole procedure for a section before starting it. Each section
states what a pass looks like, so "it seemed fine" is not the standard.

---

## 0. Preparation

1. Build and install the debug APK from the commit under test:
   ```
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
2. Prepare **two** ingest targets, because the entire point of the work
   under test is that they receive *different* shapes:
   - a YouTube account that can create a live broadcast (channel present);
   - a custom RTMP target (for example a private nginx-rtmp or a
     self-hosted server you can inspect). **Do not** use your production
     stream key for testing.
3. Have a way to see the **received resolution** on both. This matters:
   the only real proof of independent outputs is what each server actually
   received. On nginx-rtmp, `stat.xml` / the log shows the incoming
   stream's width and height. On YouTube, the stream health page shows the
   resolution being ingested.
4. Enable the floating controls overlay when prompted.

---

## 1. Single destination — backward compatibility

**This must still work exactly as before.** If it does not, stop: the
whole change is unsafe regardless of what else passes.

1. Settings → Streaming destinations: connect YouTube, switch it on.
2. Stream page: put YouTube in the **Landscape** group. Leave the portrait
   group empty.
3. GO LIVE, enter a title, start.
4. **Pass:** the stream is live on YouTube at 2560×1440 (or the 1440p
   profile you selected), audio is present, and the dashboard shows one
   live output.
5. Stop. **Pass:** the notification clears, no encoder is left running
   (check `adb shell dumpsys media.codec | grep -i c2.android.avc` shows
   nothing for this package a few seconds later), and the app can GO LIVE
   again immediately.

Repeat once with the destination in the **Portrait** group instead.
**Pass:** the received stream is portrait (1080×1920), not letterboxed
landscape.

---

## 2. YouTube landscape + RTMP portrait — the headline case

1. Settings: connect YouTube and enable it; configure the custom RTMP
   destination (server + key) and enable it.
2. Stream page: put **YouTube** in Landscape at 1440p60 and **Custom
   RTMP** in Portrait at 1080p30.
3. **Before** tapping GO LIVE, read the orientation card. **Pass:** it
   says both groups are in use, so each gets its own encoder, and no
   warning is shown. This is the card's claim — step 5 is what proves it
   true.
4. GO LIVE.
5. **Pass, and this is the only acceptable proof:**
   - YouTube ingests a **landscape** stream at the landscape profile;
   - the RTMP server shows an incoming stream at **1080×1920**;
   - both are moving (not frozen on the first frame);
   - both carry audio;
   - the dashboard names both outputs as live.
6. Let it run **20 minutes**. **Pass:** neither output drifts out of
   sync, audio does not desynchronise from video on either, and the
   device does not throttle into a stutter. Record the frame rate and
   temperature you observe.
7. Stop. **Pass:** both encoders stop, both sockets close, the overlay
   disappears, and a fresh GO LIVE works.

If step 5 shows **two identical resolutions**, the dual path is not
actually engaged. Record that as a failure and capture `adb logcat -s
RtmpBroadcastService DualOutputEngine`.

---

## 3. Reversed assignment

Repeat section 2 with **YouTube portrait** and **Custom RTMP landscape**.

**Pass:** YouTube ingests portrait, the RTMP server receives landscape.
This proves neither platform is hard-wired to an orientation.

---

## 4. Independent failure and recovery

With both outputs live (section 2):

1. **Kill one server.** Stop the RTMP server (or block its port).
2. **Pass:** the RTMP output is reported as failed **with a reason**;
   YouTube keeps streaming without interruption — check the YouTube
   preview, not just the app.
3. Bring the RTMP server back. **Pass:** the RTMP output reconnects on its
   own and returns to live, and YouTube was never interrupted.
4. **Kill the other server.** With RTMP live again, break YouTube's
   connectivity.
5. **Pass:** RTMP keeps streaming; the YouTube output is reported failed.

**Failure mode to watch for and report:** if stopping one output causes
the other to stop, or if the dashboard shows "live" for an output that is
actually down, that is a failure of this section regardless of what the
rest of the app does.

---

## 5. Audio

1. With a dual stream live, speak continuously for 60 seconds.
2. **Pass:** speech is present on **both** outputs, with no echo, no
   doubling, and no reverb-like artefact (which would indicate the audio
   was encoded twice).
3. Toggle the microphone mute in the overlay. **Pass:** both outputs go
   quiet for the mic and stay audible for game audio.
4. **The regression this build specifically fixes:** force a dual start to
   fail (e.g. put both destinations in the same group so routing refuses,
   or deny capture consent once), then GO LIVE again on the shared path.
   **Pass:** the second stream has audio. Previously a failed dual start
   could release the shared audio source and the fallback stream went out
   silent.

---

## 6. Stop and lifetime

1. With a dual stream live, press **Stop** in the overlay.
2. **Pass:** within a second both outputs end; the overlay goes away; the
   app stays responsive. **A freeze or a multi-second hang here is a
   failure** — this build moved the engine teardown off the main thread
   specifically to prevent it.
3. GO LIVE again immediately. **Pass:** it starts (a previous stop must
   not veto the next start).
4. Revoke screen capture from the Android notification while streaming.
   **Pass:** the session is interrupted and released, the user is told
   capture ended, and the app does not crash.
5. Lock the screen and unlock during a live session. **Pass:** the stream
   survives or recovers, and the overlay returns where you left it.

---

## 7. Floating dashboard

1. Drag the pill to the **right** edge. **Pass:** it moves right and stops
   flush at the right edge. (Before this build a rightward drag moved it
   *left*, and the right edge was unreachable.)
2. Drag it to all four corners. **Pass:** it reaches every corner and is
   never partly off-screen.
3. Kill and reopen the floating controls. **Pass:** it returns exactly
   where you left it.
4. Rotate the device. **Pass:** the pill is still fully on screen.
5. Open the dashboard. **Pass:** the icon is the real app icon (not a
   letter "M"), there is **no image/preview thumbnail**, and STOP / CHAT /
   ⋮ are readable without squinting.
6. Drag the dashboard itself. **Pass:** it follows your finger and stays
   where you put it. Collapse and expand it repeatedly. **Pass:** it
   toggles reliably every time.

---

## 8. Refusals and no false states

1. Put the **same** platform in both orientation groups. **Pass:** the
   orientation card shows a clear message that a platform can only stream
   one orientation at a time, and that message stays visible. **Record
   what GO LIVE does** — the group card is currently advisory at that
   point; `DestinationRouting` is what refuses the session at start, and
   its message must name the conflict. If GO LIVE starts two outputs on
   one platform, that is a defect: write it down.
2. Put both platforms in one group. **Pass:** it is accepted as a shared
   encode, and the card says one encoder carries the stream.
3. Set both groups to the **same** quality and frame rate. **Pass:** the
   card explains that this is one encode and asks you to merge the groups.
4. Disable the custom RTMP endpoint (blank server or clear the key) while
   it is selected. **Pass:** GO LIVE is refused and names the reason; the
   app never silently streams to one fewer place than you chose.
5. Look at Settings. **Pass:** Facebook and Twitch are visible, say
   "Coming soon", and their toggles are **off and cannot be turned on**.
6. Search every screen for the stream key. **Pass:** it appears only in
   the field where you typed it; never in status text, notifications, the
   dashboard, or a log line.

---

## 9. Defect-reproduction checklist (specific to this build)

Each of these reproduced on an earlier build. None may reproduce now.

| Reported problem | What to check |
|---|---|
| Pill dragged the wrong way horizontally | Section 7.1 |
| Right edge unreachable | Section 7.1 |
| Position not remembered | Section 7.3 |
| Dashboard showed "M" instead of the app icon | Section 7.5 |
| Image-type control present in the dashboard | Section 7.5 |
| Two destinations both got landscape | Section 2.5 |
| Stop caused a UI hang | Section 6.2 |
| Fallback stream had no audio after a failed dual start | Section 5.4 |

---

## Automated checks actually completed (for contrast)

These establish build integrity only:

- `Development CI` — unit tests, lint, release and debug APK builds;
- `Android Emulator Smoke Tests` — APK built, installed, launched,
  instrumented tests passed;
- `scripts/verify_release_readiness.py`, `scripts/check_duplicate_imports.py`.

They do **not** prove a stream works. Nothing in this document may be
recorded as passed until it has been run on the S25 Ultra and the observed
result written down beside it.
