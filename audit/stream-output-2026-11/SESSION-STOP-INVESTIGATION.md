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
