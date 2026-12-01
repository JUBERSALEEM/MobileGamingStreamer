# Microphone fan-noise hardening — analysis, implementation and listening gates

Date: 25 November 2026. Status: **source implemented; no Android build or listening test run**. Existing build hold retained. No measured reduction, latency, CPU/battery saving or universal game/OEM compatibility is claimed.

## Findings in the previous chain

1. The fixed -48/-54 dB gate opened on fan noise above its thresholds. The following AGC could add up to +12 dB (approximately four times amplitude), so an open-gate fan could be amplified. A fixed threshold alone cannot distinguish a fan from a quiet voice.
2. Independent multistream called AudioSource.init with AEC/NS=false,false, unlike the shared microphone path. Software processing was present, but platform effect requests differed by topology.
3. Platform effects were considered attached after creating an object and setting a property; the status returned by AudioEffect.setEnabled was not checked, and an enable failure could leave an unreleased effect object.
4. The speaker/Accessibility route intentionally skipped platform AEC/NS to retain acoustic teammate voices. Simply enabling aggressive cancellation everywhere would risk breaking a core feature.
5. The mixer required a microphone frame before sending any available game PCM. A microphone interruption could therefore silence the game feed too. This is separate from noise suppression.
6. Repeated prepare without start released effects but could leave prepared recorders behind. RootEncoder 2.8.1 AudioSource.init always calls create; MicrophoneManager has a private created flag that can remain true after a prepare-only manual release. Reusing that manager after a failed recreation is unsafe.
7. PCM bounds checks could overflow offset+size, incomplete stereo high-pass frames lost channel alignment, and non-finite gain input could reach rounding. These are stability issues, not noise algorithms.

## Implemented chain (microphone only)

```text
Android mic AudioRecord
  -> platform AEC / NS when requested, available and successfully enabled
     (still skipped on the acoustic speaker/Accessibility compatibility route)
  -> 80 Hz high-pass (two cascaded gentle poles on normal routes; one on speaker-compatible)
  -> VoiceNoiseReducer: gentle hiss low-pass + adaptive downward expansion
  -> existing smooth, hysteretic low-level noise gate
  -> speech-qualified AGC, reduced maximum boost
  -> existing soft-knee compressor
  -> reduced +1 dB presence shaping
  -> independent mic gain/mute
  -> mix with game playback (no voice DSP on the game leg)
  -> existing headroom limiter / shared AAC encode / destination fan-out
```

### Adaptive reducer design

- Pure Kotlin, local PCM only; no new permission, native/ML dependency, network transfer, recording or extra microphone.
- At 48 kHz, the gentle low-pass is designed around 7.5 kHz to reduce high hiss. It is NOT a narrow 300–3400 Hz telephone filter: higher speech consonants and lower voice harmonics matter. Lower sample rates clamp the corner below Nyquist.
- A 10 ms stereo-linked RMS side chain observes minima over eight 200 ms buckets, with bounded/asymmetric noise-floor adaptation. This is a stationary-noise estimator, NOT a human-voice classifier or a measured acoustic SNR instrument.
- A smooth downward expander reduces signals near the estimated noise floor instead of chopping to digital silence. Normal profile maximum reducer attenuation: 14 dB; speaker-compatible profile: 6 dB. Those are configured gain limits, NOT a promise of that reduction on a real fan. The separate existing gate/filter/compressor can also affect the final level.
- About 300 ms initial observation avoids a calibration mute. A brief quiet start helps estimation. A 180 ms activity hold and fast opening / slower closing gain ramps reduce syllable chopping. Detector response is windowed; the 2 ms opening gain constant is not an end-to-end latency claim.
- Noise-only estimates no longer retain a previous AGC boost indefinitely. VoiceOptimizer maximum automatic boost is +6 dB normally, +3 dB on the speaker-compatible route, rather than +12 dB. Existing user microphone gain remains separate.
- The reducer carries detector/filter state across callbacks. It does not buffer output for lookahead. The AGC uses the callback's latest activity confidence; whole-chain behavior should still be checked with actual device callback sizes, not inferred solely from reducer chunk-boundary tests.

### Deliberate limits

Fan blades, breath/wind and speech overlap in frequency. A strong fan can be louder than a quiet person; a sustained vowel can resemble stationary noise. This lightweight algorithm cannot guarantee separation, remove clipping already present in captured PCM, distinguish a teammate from room speech, or promise an inaudible fan while retaining every whisper. Aggressive filtering could remove speech along with noise. The speaker profile deliberately trades less suppression for voice preservation. If the listening gate fails, tune or revise the algorithm; do not hide failures or claim “AI noise cancellation”.

For very noisy rooms the reliable improvement is a closer/headset microphone, fan moved away from the capsule, and lower mic gain before increasing any software processing. Avoid directing airflow into the microphone. This is advice, not an app feature removal.

## Effect and lifecycle fixes

- DualOutputEngine requests platform microphone effects only for ProcessedMixAudioSource, matching shared-path intent. Pure internal/game playback is not passed through AEC/NS. The source retains its existing speaker compatibility exception.
- Enable helpers check both AudioEffect.SUCCESS and actual enabled state; unsuccessful effect instances are released. Availability queries/status reads are guarded against OEM failures. Unavailable NS does not falsely appear active or stop an otherwise working software-processed microphone.
- Idle reprepare frees old prepared inputs/effects, clears bounded queues and creates a fresh playback manager. Running reinitialization is refused. Stop clears the output sink before capture teardown; callbacks reject stopped/invalid PCM and never fall back to forwarding raw microphone data during teardown.
- The mixer can emit available game audio after a bounded mic wait instead of waiting forever for a mic frame. Mic-only operation still does not wait for game PCM. Timestamp choice uses the newer available timestamp and cannot regress behind the last emitted timestamp; this is NOT a resampling/clock-drift correction or sample-accurate AEC reference alignment. A/V and long-session drift still require device verification.
- Mixer worker publication happens before thread start; superseded workers cannot resume mixing into a replacement run. Existing gain/mute controls and bounded queues are retained.
- Incomplete stereo high-pass input is limited to full frames; overflow-safe slice checks and non-finite gain handling prevent avoidable DSP exceptions.

## Regression coverage and actual execution status

Added 11 JUnit synthetic PCM tests for stationary-noise attenuation, protected speaker attenuation bounds, voice onset after noise, immediate speech, stereo balance, reducer chunk continuity, high-hiss shaping, silence/offsets, AGC boost release, stereo frame safety and non-finite gain input. Existing DSP tests remain enabled. **These Kotlin tests have not been compiled or executed under the no-build hold.** Synthetic tones are not real-voice listening evidence even when they pass.

Added 9 source-contract checks covering microphone-only processing, boost bounds, compatibility route, dual/shared effect requests, actual enable status, mixer leg independence, stop/raw-fallback protection, reprepare/worker fencing and bounded local processing. Included them in the existing APK workflow without dispatching it. No auxiliary workflow trigger added.

At this checkpoint: **40 Python source/parser cases passed** across the release-hardening suites; declaration checks passed; no duplicate imports across 450 main/test Kotlin files; whitespace checks passed. This is source-level evidence only.

## Required listening / device acceptance before publishing

Use a private test destination and a second device/headphones for monitoring. Keep position, mic gain, fan speed and speaking level fixed between comparisons. Do not infer loudness improvement from quieter game audio; compare the microphone leg separately. Do not publish raw private recordings or credentials.

| ID | Procedure | Pass criteria |
|---|---|---|
| A01 fan-only | On the same phone/mic, record a private destination test with fan off, then fan on at normal/high speed. Remain quiet for 5–10 seconds after startup and after speaking. | Fan/room tone is reduced without oscillating volume, clicks or bursts after pauses. Record actual observations; do not assign an invented dB number. |
| A02 normal speech | With fan running, speak at normal distance, then closer, immediately at stream start and after a pause. Include s/f/th/t/k sounds and numbers. | Speech is intelligible, not muffled/metallic, beginnings/endings survive, no new clipping. Check lower and higher pitched voices. |
| A03 quiet voice | Whisper, speak softly and sustain a vowel for several seconds, with fan on/off. | No unexpected disappearance/chattering. This is an adverse case for minimum-statistics expansion; a failure is a tuning blocker, not “noise successfully removed”. |
| A04 acoustic teammates | Built-in speaker + Accessibility enabled + in-game team voice, phone mic active. Listen on remote stream, not phone speaker alone. Repeat with a quieter teammate. | Teammate voices remain audible, commentary remains clear and noise reduction does not erase the compatibility feature. Less fan reduction here is an intentional safety tradeoff. |
| A05 headset | Repeat fan/speech on wired/USB/Bluetooth inputs actually supported by the app/device. Reattach/restart as the current route policy requires. | Correct selected input, no doubled audio or false AEC/NS state; headset speech stays clear. Route changes currently resolve on capture attach, not an unverified seamless hot-switch promise. |
| A06 game-only | Stream music/game sounds across bass/high frequencies in game-only mode, mic muted and unmuted as appropriate. | No voice-band filtering of playback; independent mic mute leaves game audio intact. Overall stream mute silences both; speaker-volume control retains its previous local behavior. |
| A07 mixed speech/game | Simultaneous commentary, game effects and team voice. Change mic/game gain separately. | Neither leg intermittently disappears, loud moments are bounded, no severe pumping/echo, usable balance. Speaker recapture/echo cannot be guaranteed eliminated while preserving acoustic teammates. |
| A08 independent multistream | Repeat A01/A02/A04 with two different-profile destinations, then a matching-profile pair. | Both receivers have equivalent microphone cleanup/audio mode with no doubled microphone capture, no new drift or silent output. Verify platform effect status rather than assuming availability. |
| A09 interruption/lifecycle | Incoming call/audio focus interruption, mic permission revoke, capture revoke, Stop during start/recovery, prepare failure and 20 start/stop cycles. | No stale/raw microphone frame bursts, mic indicator leak, ghost audio or duplicate mixer. Available game feed survives a temporary missing mic leg where session policy permits continuation. Revocation/session-stop behavior remains truthful. |
| A10 endurance | At least 60 minutes gaming/streaming with fan on, including repeated speaking/quiet periods. | No accumulating delay, memory growth, crashes, worsening A/V drift or persistent gain pumping. Record temperature/battery/device observations without claiming measured savings. |

Test initial speech without a quiet calibration pause too. Keep a failure record with model/Android version, build hash/versionCode, route/audio mode, Accessibility state, fan position/speed, mic gain and redacted timestamps. Final acceptance requires the actual built Kotlin tests plus real listening, not only the source-contract checks.
