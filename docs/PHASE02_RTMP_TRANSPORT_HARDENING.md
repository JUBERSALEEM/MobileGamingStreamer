# Phase 02 — RTMP transport security and lifecycle

Date: 2026-12-15 (UTC)
Branch: `arena/5d8f3871-mobilegamingstreamer`
Pre-edit HEAD at the first Phase 02 validation: `0e1d9eee39cdac1c77503bd815e1e8191435c0a5` (implementation and harness changes were in the worktree). The user-designated branch point is `ee51f7fc492fdb330154e1c103dab9c8f6bfb892`; this checkout is shallow, so its local commit graph does not provide a verifiable ancestry path to that point. Work remained on the required current branch; no branch switch was made.
Current qualification source SHA: `7bc0b164c91612b44448b6bbde8365768615f1bc` on the same branch. This revision includes the RTMP retry/authorization hardening plus the final CI follow-up fixes recorded below; the documentation update is evidence-only.

> This is the current transport-hardening workstream. It is **not** the historical Phase 2 dual-output-engine milestone documented in `REMAINING_PHASES_PLAN.md` and the Phase 0–6 ledger. That earlier scope and its device gates are unchanged. Phase 03 has not been started.

## Status

**Current source SHA `7bc0b164c91612b44448b6bbde8365768615f1bc` PASSED both `verify_only` (production/instrumentation compilation, full JVM/module test suite, rendered-review checks, and Android lint) and non-publishing `release_verification_only` (release build/lint, signer/package identity, APK alignment, DEX, and native-page attestation).** Actions evidence artifacts were retained; no public release was published. Provider interoperability, device/receiver behavior, and long-session/thermal qualification remain **NOT VERIFIED**; this is not release approval or proof of a live broadcast.

## Phase 02 scope and outcome

- **TLS endpoint authentication:** direct RTMPS uses the verified TLS socket for either socket backend, independently checking a certificate SAN against the requested DNS name/IP while the TLS stack checks the certificate chain. Tunnel HTTPS also uses the supplied/default trust manager, strict SAN verification, and disabled redirects. The legacy direct-socket hostname-verification switch cannot disable verification.
- **Tunnel lifecycle and delivery:** RTMPT/RTMPTS requests and responses are bounded (16 MiB each); redirect following is disabled; read ensure/consume and idle request/append operations are serialized; writes fail closed at the cap; close interrupts owned in-flight requests; tunnel media-write callbacks run only after the HTTP batch succeeds, including a pending low-traffic batch flushed before a read.
- **Endpoint-scoped authorization:** staged credentials are one-shot. Credentials retained across a reconnect are permitted only for the same complete endpoint (scheme, case-insensitive host, effective port, path, and query); they are cleared at terminal/explicit-disconnect boundaries. Default RTMP/RTMPS port equivalence is covered.
- **Harness closure:** the three Python-invoked Kotlin harnesses that compile `StreamUrlValidator.kt` now include `RtmpEndpointPolicy.kt`. The RTMP receive-loop source guard now checks the owned-socket `handleMessages` path instead of the removed delay/poller design.
- **Authorization lifecycle follow-up:** staged credentials remain one-shot, while an active pair is retained only across a retry to the same complete destination. A mismatched staged pair cannot fall back to the old active pair; incomplete credentials and explicit clears retire both pending and active state. The RTMP command manager is reset before each attempt and receives only the selected pair.
- **Failure/retry follow-up:** fixed RTMP markers now distinguish TLS identity failure, TLS downgrade refusal, invalid endpoints, and permanent server rejection from transient transport loss. Both the app recovery policy and transport retry guard preserve transient `Connect.Closed`/`Publish.Failed` behavior; permanent server statuses stop without retries. The production-to-app mapping is typed and redacts callback details.
- **Build unblock:** the existing startup review passed a two-argument format-aware probe into the one-argument route API. It now calls `routeWithFormatProbe`, matching the production capability-probe signature; the associated source-structure expectation was updated.
- **Release evidence follow-up:** the non-publishing release-verification workflow now runs APK packaging attestation and preserves the native-page report with the candidate evidence. The workflow completed successfully for the current source SHA; it did not publish or attach a release.

## Validation evidence

Historical harness results below completed successfully against the Phase 02 worktree at the time noted. The current HEAD’s repeatable Python/source gates are recorded in the current-HEAD qualification table below; the detailed original Python discovery log is at [`master-readonly-audit-continuation/evidence/phase02-python-unittest-2026-12-15.txt`](master-readonly-audit-continuation/evidence/phase02-python-unittest-2026-12-15.txt).

| Check | Result |
|---|---|
| `python3 scripts/verify_rtmp_transport.py` | RTMP 2.8.1 pinned source: **69 exact files + 7 documented adaptations verified**; application health helper separately tested. |
| Focused RTMP JVM assertions (`RtmpEndpointPolicyTest`, `RtmpConnectionFailureTest`, `DeliveryStatsTest`, `TcpTunneledSocketTest`, `VerifiedTlsTcpStreamSocketTest`) | **PASS** — endpoint/credential policy, delivery accounting, local HTTP/HTTPS tunnel behavior, certificate/hostname rejection, redirects, close/cancellation and multi-destination isolation. Runner output: `Current-worktree RTMP policy/core/tunnel/TLS JVM assertions passed`. |
| `MGS_KOTLIN_TOOLS="$PWD/.cache/kotlin-tools" python3 tools/jvm-harness/run-pipeline.py` | **135 test classes; 1,074 passed; 0 failed.** Two non-fatal Kotlin warnings were emitted (an always-true DSP condition and a shadowed test extension). |
| `MGS_KOTLIN_TOOLS="$PWD/.cache/phase02/harness-tools" python3 -B scripts/test_audio_dsp_jvm.py` | **4 test classes; 55 passed; 0 failed.** One non-fatal always-true DSP condition warning. |
| `MGS_KOTLIN_TOOLS="$PWD/.cache/phase02/harness-tools" python3 -B -m unittest discover -s scripts -p 'test_*.py' -v` | **304 Python tests passed; 0 failures/errors.** Its nine nested Kotlin harnesses reported **805 passed across 95 test classes**. |
| `python3 scripts/check_duplicate_imports.py` | **978 Kotlin files checked; 0 duplicate imports.** |
| Focused integrity/whitespace | `git diff --check` passed. |

## Current-HEAD CI qualification — source SHA `7bc0b164c91612b44448b6bbde8365768615f1bc`

| Check | Run / result |
|---|---|
| `verify_only` (run #921, ID `51259539140`) | **PASS.** Exact-source provenance/import checks, production and instrumentation compilation, Robolectric SDK 34 pre-cache, all Gradle JVM/module tests, production Clay/Neu review rendering and source attestation, and Android lint passed. Verification evidence artifact `scene-verification` is retained in Actions (24,486,875 bytes); this mode did not package an APK. [Run details](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/51259539140). |
| `release_verification_only` (run #922, ID `51260922188`) | **PASS.** Exact-source release build and lint, development signer/package identity, APK alignment, DEX integrity, and native-page attestation passed. Non-publishing evidence artifact `release-verification-7bc0b164c91612b44448b6bbde8365768615f1bc` is retained in Actions (22,862,745 bytes). No release, tag, or publication was created. [Run details](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/51260922188). |
| Intermediate `verify_only` (run #920, SHA `4d413cf90c041f198f9a623e76f5d7bc4dcb2693`) | **FAILED one stale structural assertion** in `ServiceWiringStructureTest` about direct-stats accounting. The production code intentionally records an already-attempted response even if a session fence is invalidated; the source contract was updated in `7bc0b16`, and #921 passed. [Run details](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/51258583353). |
| Earlier `verify_only` (run #919, SHA `da3d75b19591072c517646a3552d69abf877884d`) | **FAILED nine tests**, then resolved before the current-SHA pass. The follow-up fixed chat auth recovery being left behind a 180 s REST floor, released the gRPC open deadline after a terminal stream error so bounded chat-ID re-resolution can proceed, made the send-rate test exercise gRPC rather than assume REST-only 5 s polling, filtered channel-title assertions past ledger telemetry, aligned the parameter-error test with terminal 4xx policy, and updated direct-spend source contracts to the current helper signatures/accounting. [Run details](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/51256140119). |
| Earlier `verify_only` (run #917, SHA `da3d75b19591072c517646a3552d69abf877884d`) | **CANCELLED.** Production/instrumentation compilation passed, then the Robolectric Maven pre-cache step remained active for about 46 minutes; tests did not start. The later #919 run completed its test task. |
| Local Python/source gates | **304 Python tests passed** in the filtered suite; the unfiltered discovery cannot import 9 JVM/Kotlin harness wrappers because this sandbox lacks the Android/JVM build toolchain. RTMP source manifest passed (**69 exact + 7 adaptations**); scene-engine provenance passed (**48 exact + 17 adaptations**); duplicate-import scan passed (**978 files, 0 duplicates**); release-readiness, streaming-wiring, release-workflow, and native-page source checks passed. |

The release-verification job produced a development-signed APK and completed attestation; the APK/evidence are retained in GitHub Actions, not in this workspace. The current source has green compile/test/lint and non-publishing packaging-attestation evidence, but this is not device or provider qualification.

## Remaining gates / limits

- No instrumentation tests were executed on a device/emulator. The release artifact uses the development signing key and was not published.
- The direct TLS and tunnel tests use local JVM fixtures. No real RTMPS/RTMPT provider, YouTube ingest endpoint, remote receiver, Android network stack, or S25 Ultra was exercised.
- Provider certificate-chain/SAN/SNI compatibility, retry behavior against real ingest services, received stream delivery, and long-session/thermal behavior remain **NOT VERIFIED**.
- Other audit items are intentionally not closed by this phase: RTMP command/AMF parsing and control-plane logging review, exact packaged dependency/binary provenance, and broader application/device acceptance remain separate work.

## Files changed for this workstream

Original transport and focused harness changes: `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt`, `RtmpEndpointPolicy.kt`, `rtmp-transport/src/main/java/com/pedro/rtmp/utils/socket/TcpTunneledSocket.kt`, `RtmpEndpointPolicyTest.kt`, `TcpTunneledSocketTest.kt`, `rtmp-transport/upstream-manifest.json`, plus the Python harness/source guards listed above. Current qualification follow-up: `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpConnectionFailure.kt`; `RtmpConnectionFailureTest.kt`; `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/{PipelineLifecycle,OutputPipeline,EncoderRecoveryPolicy,StreamConnectionPolicy}.kt`; their reconnect/recovery tests; `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/{YouTubeChatProvider,YouTubeChatTransportCoordinator}.kt` and focused chat policy/recovery tests; current direct-spend structural tests; `.github/workflows/release-verification.yml`; and the format-aware startup capability-probe call in `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt` with its structure-test expectation.
