# Thermal management implemented, scope bounded

ThermalWorkloadMonitor is owned byRtmpBroadcastService lifecycle. API29 thermal listener is installed with an application main executor; stop removes it and increments generation so late events cannot mutate a new owner. Thermal headroom(API30+) is sampled no faster than10s using the existing2s heartbeat, for BOTH streaming routes. No new poller, network/API traffic, device-name table or hidden persistence.

ThermalWorkloadPolicy is pure monotonic state:
- OS severe(status>=3) or finite headroom>=0.9 persisting10s caps **optional local monitor** at30FPS.
- OS critical(status4–6) caps it immediately at15FPS; new stream startup is refused with an actionable explanation.
-120s continuously cool(status0–1, available headroom<0.7) restores60FPS monitor budget. Unknown status never constitutes cool proof; clock rollback resets streaks. Pressure cannot increase the budget.
- Encoded output resolution/FPS/bitrate and audio are untouched. The monitor cap is a workload reduction, NOT a claim of lower SoC temperature, guaranteed safety or a solution for an overloaded encoded profile.

UI explanation is shown inPipelineDiagnosticsCard and expanded foreground notification; notification refreshes when the budget changes. Numeric recording fields distinguish local-monitor budget from encoder/outputFPS. Missing readings remain unavailable; OS thermalstatus is not SoC temperature. No zero-heat promise.

## Deliberately unfinished
This is not the entire requested thermal controller. It does not yet derive safe per-output live adaptation from sustained frame/CPU/GPU/encoder evidence, reserve game headroom, learn persistent device profiles, or perform acknowledged codec-quality transitions/recovery. Doing that without native measurements and UX-confirmed transition safety would silently degrade outputs or destabilize capture. Per-lane overload diagnosis and explicit user-approved output reconfiguration remain required. Only the safe non-encoded-workload dimension is automated here.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
