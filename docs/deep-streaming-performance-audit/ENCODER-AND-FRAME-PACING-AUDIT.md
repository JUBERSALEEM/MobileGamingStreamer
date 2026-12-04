# Encoder and pacing audit

EncoderWorkloadAdmission/Reader count canonical codec aliases and advertised instances across actual encode groups, evaluate requested sizes/rate/bitrate/hardware surface support. Admission is a capability screen, not simultaneous throughput certification. Production does not silently substitute software or lower profiles. Android MediaCodec.configure can still fail after advertised admission; startup is all-or-nothing, runtime failure scoped to actual group.

OutputFrameClock preserves rate phase across high-refresh capture and skips missed deadlines without catch-up bursts. New capture is latched once then each due group composes independently. Static repeat floor reuses actual latched content; this is NOT a fresh capture event. Existing static repeats can continue after an undetected producer freeze outside resize; no claim they prove liveness. Need staleness diagnosis that distinguishes legitimate static content before changing behavior.

Probe distinguishes CAPTURE_ARRIVAL, CAPTURE_ACQUIRE, EGL_PRESENT, ENCODER_DRAIN_WAIT, transport enqueue and other bounded stages. Configuration FPS, presentation FPS, encoded buffers, socket sends, remote received frames and authoritative LIVE are different facts. No reliable end-to-end or receiver FPS measured here. A transport enqueue is not packet transmission.

Hardware1440p60 tests had three explicit emulator assumption skips in preceding run; preserve that result. Sustained30/60FPS, frame interval percentiles, encode-to-send latency and mixed-profile codec limits require real source/receiver measurements. Safe fallback must be explicit user-selected supported profile, not silent runtime reduction.
