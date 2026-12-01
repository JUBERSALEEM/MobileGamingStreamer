# Multistream early-stop investigation

Candidate, not hardware-certified. User reports rendering repaired in 0.5.57,
but a broadcast stops within seconds; no device stop trace available yet.

Confirmed code defects addressed:
- Service cancelled every output when one transport retried or failed before
  the complete selected set was simultaneously live.
- Initial transport failures bypassed bounded independent recovery.
- Global 25-second startup rollback could cancel a healthy sibling or a valid
  per-output recovery episode. Replaced by a non-destructive status checkpoint;
  initial connections now have the same per-output attempt deadline as retries.
- Stats workers used a reusable boolean cancellation flag. An old in-flight
  request could observe a new session's flag, then queue an unscoped stop for an
  old YouTube event. Added generation checks on worker loops, response handling,
  and the posted external-completion stop.

Regression tests added for startup recovery and budget exhaustion preserving
an already-live sibling. Full LIVE still requires media on every output;
partial delivery is reported as partial. Encoder allocation remains a startup
resource prerequisite. No rendering, audio routing, permission, or key changes.

Open validation: Android CI compilation/unit/instrumentation, receiver-side
fault injection, device stop trace, thermal/long-duration runs. Policy tests do
not prove socket reconnection or hours of physical-device streaming.

## Follow-up: critical logs and silent-stall recovery

- Existing uncaught-exception capture remains the crash authority; stream
  incidents reuse its private preferences and copy/dismiss dialog. Crash reports
  take precedence. Reports redact before storage/read, bound lines/size, and do
  not upload automatically. Reports surface in foreground status handling or on
  next resume/launch, never by launching an activity over a game. Native crashes,
  ANRs, abrupt OS kills and power loss are not guaranteed to yield a Java report.
- Major output/auth/recovery failures and abnormal stops persist the session
  timeline and output states. No per-frame log writes. Ordinary user STOP does
  not raise an incident. Copying is explicit; user must review before sharing.
- Independent live outputs now sample actual socket-byte progress on the same
  recovery scheduler every five seconds; 30 seconds without progress initiates
  the existing generation-scoped bounded retry. New transports reset baseline.
  Initial LIVE proof also requires positive bytes, not just queue-consumed frames.
- CI 46484800785 stopped before compile because the version changelog section
  was missing. Added required changelog and synchronized in-app version label.

Executed host validation: production Kotlin policy/lifecycle/watchdog/redactor
compiled with Kotlin JVM; 23,282 assertions passed (1,000 startup failure/budget
cycles and 12 simulated hours of socket-byte samples). 18 multistream Python
structure tests passed. Readiness source audit, duplicate imports and diff
whitespace passed. These are NOT a physical-device/RTMP receiver soak. Added
three actual Android report-storage instrumentation tests to the existing APK
install verification job, alongside the 12 rendering tests.

Follow-up review found two telemetry authority defects in the shared-encoder
path: the primary stop watchdog ignored advancing socket bytes if bitrate
callbacks fell silent, and secondary/extra samples manufactured a fresh bitrate
timestamp from a cached positive value. The primary now uses accepted actual
byte-progress time; secondary/extra timestamps advance only in actual callbacks.
Added a monitor regression for bytes continuing without callbacks, silence, and
session reset. The existing strict privacy-deletion structure test needed its
expected deletion chain extended to include the new stream-report key (not
removed or bypassed); all 87 Python tests now pass. In-app/web privacy wording
includes critical stream reports. CI 46485953564 failed at this pre-compilation
source-test gate, not an APK/codec execution.

Android CI 46486240390 compiled and executed 2,524 unit tests: 2,521 passed;
three old contract assertions failed (startup failures final, old stats method
signature, old COPY REPORT label). Updated those assertions to the intentional
new contract, retaining quota-partition checks and adding worker-generation and
critical-stream UI checks. No test excluded or ignored. New Android storage
instrumentation has not executed yet. Latest source validation is pending rerun.

## Successful Android validation

Run 46487209691, app/test source 76897a2dbd7eed90eaf95ba94076e79cd793f87a:
2,524 unit tests passed; lint, release signing/package checks and APK build passed.
Release APK v0.5.58/code69 (59,262,582 bytes) installed and launched on API34
emulator and stayed alive at the 10-second launch check. All 15 instrumented
tests passed: 12 existing rendering/projection tests plus the three critical
report private-storage/redaction/priority tests. No failed tests excluded.
Not a broadcast receiver soak; hardware/network/thermal acceptance remains open.
