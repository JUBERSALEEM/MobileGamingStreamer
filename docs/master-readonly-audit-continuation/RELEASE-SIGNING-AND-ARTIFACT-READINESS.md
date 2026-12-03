# Release signing and APK/AAB readiness

**Status: NOT READY; PARTIAL configuration / BLOCKED artifacts / OWNER ACTION REQUIRED signing and Console.**

## Current configuration

app/build.gradle.kts debug signing input is repository development key. Debug variant .debug package/-debug version; release base package explicitly uses debug signingConfig, minifyfalse. Development release intent documented, not production upload identity. No passwords/keys reproduced/generated/changed. Current declared0.5.77/code88 not verified installed version. Need final manifest/package/version/cert/debuggable/splits/hash.

## Read-only historical metadata

GitHub query reverified run46994095593 success source4d22dc6d386116dec5ea5fd3a3d2067a262eae57, publisher46996670194 successd725ba20baf3dadb12f0e78963dc955cadc108db. Release v0.5.77-debug.830 metadata asset87486780bytes, digestf2c5f33fc349acedb0e5fd317c60a444469f16d0936a529aa031ed43bacd2145. Server metadata matches prior notes, **not downloaded binary inspection now**. v0.5.55 other older source also visible. None current dirtyHEADe1dc6cb evidence. Release metadata saved in evidence/github-artifact-metadata.json; run metadata separately in evidence/github-ci-run.json and github-publisher-run.json.

No localAPK/AAB or resolved library binary. No release download followed unavailable assetCDN, no build/publish. Supplied artifact could be inspected read-only, but source provenance must match before current verdict.

## Owner signing plan, no credentials requested

Confirm existing Play package/lineage/AppSigning status before decisions. Upload key vs app-signing key roles, access/recovery/rotation/offline backup and restricted CI secret injection. Don't send credentials in chat/report. Production task must fail closed, not debug fallback. Existing development key preserved for known-good installs.

Play-distributed cert may differ upload/debug: register actual package/cert OAuth client, test Play-installed auth. Same key with different package isn't same upgrade; changing key can block existing updates. No speculative key/appId change.

## Authorized future artifact sequence

Freeze source hash+toolchain/modules/proto/dependency graph in isolated environment. Inspect merged release permissions/components/provider/security/SDK/package/version/debuggable/testOnly. Resolve hashes/SBOM/license/CVE/native allABI/ELF+ZIP16KB/secret scans. After explicit signer/artifact approval, APK+AAB with logs/hash/cert/lineage; apksigner verifyAPK, bundletool validate/generate/install splits, manifestAAB/split and device installed identity. Test upgrade and full streaming/audio/30and60min physical cases, policy/Console/OAuth closure, staged rollout with rollback/AndroidVitals. AAB output isn't supportZIP; generated bundle doesn't equal approved Play release.

## Exact blockers

No JDK/Gradle/SDK/cache/required artifact-host access, no current merged manifest/releaseGraph/APK/AAB/signature, no owner Play lineage/OAuth metadata, no physical upgrade/receiver acceptance. Android plugin permits assemble/bundle in principle, not actual successful build. No signing/cache/build/CI behavior modified to get around restrictions.

