# Open gates — do not hide behind CI

- P0 original phone capture-after-resize cause unproven. Need exact failing APK SHA, redacted lifecycle trace, selected capture mode and Android build; current symptom alone cannot distinguish producer/callback/acquisition/GPU failure.
- No supplied device/receiver access; CPU/GPU/thermal/memory/pacing/AV/endurance unmeasured. No sustained profile certification.
- New real-projection tests and exact-source build pending; tests may expose failures requiring repair, not weaker assertions.
- Current generation is observed size-request generation, not producer-buffer identity. Same endpoint retained on resize. Tests do not yet assert real resized pixel geometry/encoder propagation/physical rotation.
- Shared-GPU driver stalls can defeat independent presentation workers. Safe retirement may retain resources indefinitely under native hang; not a proven recovery solution.
- Capture failures terminal with explicit legitimate restart guidance; automatic capture recovery not implemented or claimed. Transport attempts separate.
- Static repeat timestamps are encoder pacing, not capture freshness. Stale-source detection outside resize needs legitimate-static versus frozen-source evidence.
- Bounded diagnostics and prior policy tests do not prove all lifecycle interleavings, actual network nonblocking behavior, codec capacity or context-loss recovery.
- Thermal policy limits speculative work, not encoded-quality adaptation; physical benefit unmeasured.

Mission remains IN PROGRESS until root cause/correction and requested verification gates are established. No audit-only completion claim.

## Final checkpoint update

New exact-source Android/native verification PASS for2d2dcb8, including24actual rotations. This replaces the earlier pending new-CI bullet, NOT physical acceptance. The pending-notification discard and deadline-renewal/starvation hazards are corrected/tested. Original Samsung incident causal equivalence is still unconfirmed without its binary hash/trace and device reproduction. No actual GPU/CPU/thermal/endurance/receiver/AV measurements, supported-concurrency proof, platform context-loss recovery, fresh-consent VD recreation stress or complete real-network partial-failure test was performed. No unconditional mission completion claim.
