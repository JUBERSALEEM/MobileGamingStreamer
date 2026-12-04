# Thermal, CPU and memory

PerOutputThermalPolicy combines fresh OS thermal state and actual group mailbox-pressure signals; thermal global versus destination pressure remain distinct. Budget changes only speculative slot depth2→1; outstanding leases never revoked. Hysteresis/minimum intervals/known-cool recovery and missing-data safety are unit tested. Audio/encoded resolution/rate/bitrate are not automatically changed. This is not measured cooling or encoded-quality adaptation.

Bounded structures: capture size mailbox latest-only; two texture leases per group; RTMP backlog policy bounds library queue; diagnostics bounded/redacted/off by default. Capture waiting is event-driven with bounded lifecycle checks. Animated scenes/video intentionally need repeated work; IMAGE source is conservatively continuous and may over-render static images. That is a profiling candidate, not permission to disable animation.

GPU texture cost quantified structurally; CPU%, GPU%, native heap, graphics allocation growth, GC rate, battery drain and temperature: UNMEASURED in this environment. Need sessions at identical content/brightness/network/profile with diagnostics off and bounded diagnostics on, compare baseline/candidate without erasing app state. Driver resource retention on hung worker is a safety tradeoff, not proof of leak-free recovery. No blanket low-overhead claim.
