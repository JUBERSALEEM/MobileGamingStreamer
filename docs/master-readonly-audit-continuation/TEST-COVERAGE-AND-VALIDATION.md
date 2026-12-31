# Test coverage and executed evidence

**Status: PARTIAL. Automated source checks completed; no Android build/emulator/phone verification.**

## Exact executed commands/results

- python -B -m unittest discover -s scripts -p 'test_*.py' -v: **117PASS**, unittest0.030s, evidence/python-source-tests.txt full names/output. Imports/write calls inspected before execution: mostly source reads; verifier/native fixtures create TemporaryDirectory outside checkout. -B avoids bytecode writes.
- python -B scripts/check_duplicate_imports.py: **669Kotlin files/0duplicates**, evidence/import-check.txt. app+scene scanner, not transport-wide compilation/typecheck.
- python -B scripts/verify_scene_engine_upstream.py: **49exact upstream +16documented adaptations** at5cff4582bbb5f1eb385cc4ef41e34cccf15e783f, evidence/scene-upstream-verification.txt. Manifest/hash integrity only, not semantic adaptation safety/build or vulnerability proof.
- Audit-local path/hash/CSV validators: evidence consistency, not app functionality.

Branch/HEAD unchanged, original844/extended863 plus existing-file hashes verified at checkpoint. No historicalCI passes attributed to current source. No capture/receiver/thermal output generated.

## What these actually prove

Source guards assert text/manifest/disclosure/source-native wiring, independent hardware codec call pattern, keyframe counters, resource completion setup, startup UI feedback, queue/scene cache references, ingest reservation. PASS means expected code/configuration pattern, not runtime driver executed it. Native tests synthetic ELF/ZIP parser, not actual appSO. Upstream verifier fixtures assert tamper/missing/duplicate/adaptation handling, not actual source correctness.

Original TESTS-AND-DEPENDENCIES.md inventories Kotlin test files/methods;Test source filenames are not executed-test counts.211changed test-root paths still require individual semantic assertions review; substring presence can pass dead/unreachable code, NOT coverage proof.

| Level | Evidence available | Missing/why |
|---|---|---|
|Kotlin pure policy |clock/lifecycle/backlog/audio/provision test sources |no JVM/Gradle/kotlinc current run |
|Mock integration |fakeHttpTransport/MockWebServer/inprocessgRPC |no generated proto/Gradle current run; new Manual tests missing |
|TLS/security |socket source/negative protocol |no exact packaged binary/Android trust harness; valid/mismatch/expired/untrusted not executed |
|UI/pixel/projection |instrumentation paths existing |no SDK/emulator/ADB/APK |
|Native/build |synthetic parser passes |no actual final libs/ZIP16KB/manifest |
|Thermal/game |stage counters/recording code |no phone/game/receiver30and60min |
|Audio |PCM/sample-clock/reservoir sources |actual concurrency/routes/AAC sync untested |
|Policy/Console |source/official excerpts |owner facts/form access absent; no automated compliance equivalence |

## New assertions required, not implemented

Manual before first tick -> no optional stats; mode switch interruption -> no unsolicited poll; manual/quota retry and conservative counter; stop invalidates inflight publication. Shared4s vs dual10s capture routes; dual terminal firstframe no false recovery; shared fresh consent. Wrong-host TLS fails before key and across reconnect. Mic-running/system-silenced distinct, local versus authoritative messages after missed pages. Cache source/programme/draft/blur/transition matrix correctness and slow preview sibling receiver pacing.

All30 owner scenarios retained original TEST-MATRIX.csv with current release NOT VERIFIED: install/launch/permissions/projection/start/firstframe/single/two/max/identical/different/minimize/restore/rotation/lock/network/recovery/siblingfailure/stopone/mic/game/sync/chat/longrun/thermal/lowmemory/background/shutdown. Need actual outcomes tied sourceAPK identity, not new count of tests. No workflows dispatched/rerun or artifacts built.

---

## Phase 02 RTMP follow-up — executed local evidence (2026-12-15)

This addendum supersedes the older counts only for the listed current worktree checks. The repository remains a shallow checkout; branch name was confirmed as `arena/5d8f3871-mobilegamingstreamer`, with pre-edit HEAD `0e1d9eee39cdac1c77503bd815e1e8191435c0a5` at test time. The user-designated branch point `ee51f7fc492fdb330154e1c103dab9c8f6bfb892` is present as an object but its ancestry to this shallow history could not be verified locally. No branch switch or CI dispatch occurred.

| Command / gate | Result |
|---|---|
| `python3 scripts/verify_rtmp_transport.py` | Pass: RTMP 2.8.1, 69 exact upstream files + 7 documented adaptations. |
| Focused RTMP JVM assertions | Pass: endpoint policy, one-shot destination-bound authorization, connection-failure classification, `DeliveryStats`, local HTTP/HTTPS tunnel, direct TLS hostname/chain verification. |
| `MGS_KOTLIN_TOOLS="$PWD/.cache/kotlin-tools" python3 tools/jvm-harness/run-pipeline.py` | Pass: 135 test classes, 1,074 passed, 0 failed. Non-fatal Kotlin warnings: an always-true DSP condition and a shadowed test extension. |
| `MGS_KOTLIN_TOOLS="$PWD/.cache/phase02/harness-tools" python3 -B scripts/test_audio_dsp_jvm.py` | Pass: 4 test classes, 55 passed, 0 failed. |
| `MGS_KOTLIN_TOOLS="$PWD/.cache/phase02/harness-tools" python3 -B -m unittest discover -s scripts -p 'test_*.py' -v` | Pass: 304 Python tests, 0 failures/errors; nine nested Kotlin harnesses reported 805 passed across 95 classes. Full output: `evidence/phase02-python-unittest-2026-12-15.txt`. |
| `python3 scripts/check_duplicate_imports.py` | Pass: 978 Kotlin files, 0 duplicate imports. |
| `git diff --check` | Pass. |

Three earlier import/compile errors in `test_asi_adaptive_learning.py`, `test_audio_learning_context.py`, and `test_media_configuration.py` were caused by omitted `RtmpEndpointPolicy.kt` inputs; all three scripts now include that source and the full discovery run passes. The RTMP receive-loop source assertion was updated to the current owned-socket design and passes.

These are local JVM and source-level results only. Android Gradle compilation/unit tests, emulator/device execution, CI, real provider TLS/interoperability, RTMP/RTMPS receiver delivery, and thermal/long-session behavior were **not run** and remain **NOT VERIFIED**. The complete Phase 02 record is [`../PHASE02_RTMP_TRANSPORT_HARDENING.md`](../PHASE02_RTMP_TRANSPORT_HARDENING.md).

