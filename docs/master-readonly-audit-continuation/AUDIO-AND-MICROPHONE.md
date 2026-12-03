# Audio/microphone paths and limitations

**Status: PARTIAL source investigation; PHYSICAL TEST REQUIRED.** RECORD_AUDIO and all mic/game/mixed functions preserved. No universal teammate-voice/concurrent-capture guarantee.

## Permission-to-destination trace

MainActivity disclosure -> runtime RECORD_AUDIO -> broadcast review -> microphone FGS for selected physical-mic mode -> RtmpBroadcastService.buildAudioSource -> source AudioRecord -> DSP/PCM -> AAC -> local RTMP clients -> receiver. Projection consent additionally required for internal playback.

Mic-only selects ProcessedMixAudioSource(false): mic callback VoiceOptimizer -> gains/master -> output with capture timestamp; no mixed-worker. Game-only selects upstream InternalAudioSource(projection) plus GameStreamAudioEffect, NOT ProcessedMixAudioSource (which always creates mic). Thus game-only still needs RECORD_AUDIO but shouldn't activate physical mic. Mixed source creates separate mic and playback managers, playback config MEDIA/GAME/UNKNOWN. Source same-profile/capture-policy limits apply; VOICE_COMMUNICATION not generally capturable.

MicrophoneAudioSourcePolicy: accessibility+external -> VOICE_RECOGNITION, accessibility only -> DEFAULT, else MIC. Preferred input set on attach; service says headset changes resolve next attach, not guaranteed seamless mid-session. Source selection inspired by other app is not independently proved concurrency right.

## Teammate and acoustic speaker paths

Digital teammate voice only if eligible source usage/policy permits. Speaker acoustic pickup is physical mic/environment, not digital capture; headsets may remove it. preserveSpeakerPlayback=true when accessibility instance, no preferred input and voiceFocus=false: skips platform AEC/NS and uses gentler software path. This is a real bridge-related behavior difference, not just same manager class. Can preserve speaker teammates AND unwanted echo/duplicate game/nearby speech. DSP/source policy and OS service privilege must be tested separately. No privacy-source bypass.

## Mixer/clock/resource semantics

Two ArrayBlockingQueue(8); offerLatest drops oldest overflow. Callbacks copy/process PCM.100ms reservoirs,30ms startup jitter buffer,10ms ticks (480frames48k/441frames44.1k) consume exact sample counts preserving tails; missing leg silence, not replay.48k stereo PCM192000bytes/sec/leg,1920bytes/tick payload excluding copies/allocations. Gains/mute independent; master clipping/DSP follow mix. More than10ticks late: sample clock skips elapsed samples and clears stale queues, intentional gap not lossless recovery.

Pcm16FrameReservoir drops complete interleaved frames, allocates zero-filled output per take. PcmSampleClock cumulative samples reduces callback jitter. SessionMediaClock video monotonic epoch follows upstream AAC frameTime-startTime convention. Receiver drift still needs measurements across resampling/routes/reconnect; common clock doesn't prove zeroAV drift.

Independent engine encodes AAC once and fans out. Shared route uses library AAC. FIRST_COMPATIBLE audio may use platform software AAC, not forbidden software-video fallback. Actual sample config/ASC/encoded timestamp behavior depends resolved binary.

## Running versus system silence

stop nulls output/running, interrupts mixer, frees effects/recorders and joins300ms. Callbacks guard running, isRunning checks recorders. Source search app+pinned encoder found no AudioRecordingCallback/isClientSilenced observation: Android can keep recording “running” while policy silences it. New observability finding, not proof S25 audio lost. Low RMS alone cannot distinguish acoustic silence from OS policy silence.

## Required tests and Android contracts

Unit reservoir tails/overflow/sample rate/channel/gain/clipping/mute/timestamp/revoke; source-start failure leg and AEC unavailable. Physical speaker/wired/BT/USB, game mic competition/privacy-sensitive source, bridge off/on with matched DSP/source, plug/unplug, selected-app/lock/revoke, AAC receiver chirp+flash0/30/60min and reconnect. None executed physically.

Official docs accessed2026-11-25: https://developer.android.com/media/platform/av-capture (most restrictive source usage/capture policy), https://developer.android.com/media/platform/sharing-audio-input (ordinary apps can be silenced; service/UI/private source sharing rules). Documentation describes platform behavior, not every OEM/game. Need actual allowed-source statement, no all-game voice promise.

