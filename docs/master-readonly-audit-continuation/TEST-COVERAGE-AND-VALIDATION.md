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

