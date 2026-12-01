# Multistream reliability acceptance

The host/JVM tests exercise production lifecycle and watchdog policy. They are
not an RTMP receiver soak, Android codec stress test, or proof of physical-device
stability. Use the existing Android CI/APK install job; do not bypass real
projection consent, OAuth, or release signing.

## Automated gates

- `python -m unittest discover -s scripts -p 'test_*.py'`
- `python scripts/verify_release_readiness.py`
- `python scripts/check_duplicate_imports.py`
- Existing CI: unit tests, lint, signed APK/package checks, install/launch, and
  15 instrumentation tests (12 rendering/projection tests plus three private
  incident-report storage tests).
- `OutputReconnectTest`: startup failures, sibling isolation, bounded budgets,
  reconnect handshake without media, stale lifecycle events.
- `OutputProgressWatchdogTest`: exact silence boundary, generation/counter reset,
  independent sibling health, 12 simulated hours of byte progress.
- `StreamHealthMonitorTest`: advancing socket bytes without bitrate callbacks,
  stalled bytes, timestamp validation, health hysteresis, new-session reset.
- `StreamIncidentTest`: redact before persistence, report size bounds, latest
  incident replacement, crash priority and user dismissal.

## Physical-device / two-receiver matrix (pending)

Use synthetic screen content and private test endpoints; never paste stream
keys into logs. Monitor both receiver recordings, not just app LIVE status.

| Fault or workload | Expected outcome |
|---|---|
| Delay/refuse one initial RTMP connection | Healthy output keeps delivering; failed output retries within budget; status is not full LIVE |
| Brief network interruption for one receiver | Only that output reconnects on its own endpoint and next keyframe |
| Blackhole socket after publish | No byte progress triggers recovery after 30 seconds plus sampling cadence; healthy sibling unaffected |
| Accept handshake but no media | Per-output media deadline expires; handshake alone never confirms LIVE |
| Invalid key for one destination | Report permanent failure without aggressive retry; healthy destination continues |
| Exhaust retry budget | Destination becomes FAILED, no infinite retry loop; other outputs keep running |
| Restart while old YouTube poll is delayed | Old response/post cannot stop the new broadcast |
| Static screen | Last actual captured frame is repeated; no synthetic black LIVE proof before first capture |
| Landscape + portrait; independent settings | Each receiver has its requested dimensions, crop/scaling and upright overlays |
| Long gaming session with mic/game mix | Watch receiver video/audio continuity, thermal pressure, memory and codec resource counts |
| Repeated start/stop with new consent | No accumulating codecs, capture sessions, socket senders, recovery executors or audio workers |
| Critical failure while app backgrounded | Report stays private; popup appears when app resumes, not over the game |
| Crash | Existing platform handler still terminates normally; copyable Java crash report on next launch where capture succeeds |
| Dismiss/clear diagnostics | No repeated old popup; clear-history removes reports/breadcrumbs without changing accounts or keys |

For each run record app version/build, Android/device, actual output profiles,
receiver timestamps, fault start/end and observed recovery. Inspect COPY LOGS
for secrets before sharing. An ANR, native crash, sudden kill or power loss may
not run the Java crash handler. Do not mark any row passed without its evidence.
