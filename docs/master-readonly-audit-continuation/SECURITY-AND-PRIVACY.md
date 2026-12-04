# Security/privacy data lifecycle and attack surface

**Status: PARTIAL. Inspected controls verified at source scope only; no penetration/binary SDK/CVE clearance.**

## Data lifecycle

Screen/app pixels: fresh consent -> OES scene -> AVC -> selected endpoint; no screen readback in native routes inspected, but media/widgets use bitmaps. Mic/environment/game audio: runtime grant/selection/projection for playback -> PCM/DSP/AAC -> selected endpoint. Acoustic pickup can capture nearby people. Endpoint/key: user or provider ingest, memory+optional vault; plainRTMP/TLS-host/log paths remain security issues. Google access token/provider cache and Twitch vault support linked integrations; unlink generation-fences/revokes exact old grant. Chat author/text/id kept bounded bus and local counters, transmitted on send. Scene/media URIs untrusted content; full import/archive/size/decode review not complete. Private diagnostics exported explicitly, no automatic developer upload found in inspected route; complete payload/retention evidence still needed.

## Storage/crypto

StreamKeyVault.saveSecret uses AndroidKeyStore AES256-GCM randomized IV128-bit tag, private preferences Base64 ciphertext. load corruption/decryption failure clears slot/null; key missing can create replacement. No claim hardware-backed or user-auth-gated. allowBackup=false source declaration, not all SDK/OEM migration certification. No credential contents included/new key generated; development keystore preserved, not production upload identity.

## Components/IPC

Launcher exported; audio/auth/capture/overlay non-exported; accessibility protected system binding. FileProvider exported=false, grantUriPermissions, only cache/pipeline-reports XML. Need dummy report path traversal/canonical path/URI expiry/grant-revoke tests. API33 dynamic receivers NOT_EXPORTED, older signature internal-control permission. Immutable PendingIntents, package-targeted commands; verify unprivileged second app cannot stop/start/mute/change scene or read reports. No direct exported deeplink handler found in inspected manifest; SDK merged components unknown.

## Network/logging/untrusted data

Network report traces disabled Java RTMPS host identification and plaintextRTMP. REST HTTPS rejects cleartext/disables redirects, Twitch explicit hostname, gRPC TLS; not a whole-app transport guarantee. Local RtmpClient raw server descriptions/onStatus, sender exceptions/tunneled URLs bypass app redactor. Actual secret leak unobserved; source bypass known. Inject dummy keys/provider token-shaped messages and inspect all logcat/export/crash/UI, including exception stack content. OS ordinary app log-access restrictions don't make exported owner diagnostic safe automatically.

No direct WebView constructor/JS bridge/external DexClassLoader or self-update/installer found by grep scope evidence/sensitive-apis.txt. Not binary absence proof. HTML docs/browser display is not scraping; internal packaged modules not external executable loading. Oversize/malformed imported media, URI persistence/file paths and reports/archive tooling remain available source semantic-review work.

## Privacy disclosures and exact gaps

ProductPages and docs/privacy-policy.html draft exist. Hosting/control/legal identity/private contact/retention/deletion/SDK practices unknown. User-initiated transfer may exempt sharing form field under conditions, not secure handling/all collection. No truthful “collects nothing” signoff from source alone. OAuth linking isn't automatically app account creation; external signup/business needs owner decision for deletion applicability.

Closure: resolved SDK data map/manifest/artifact secret scan; source import/media/archive review; receiver/FileProvider/IPC instrumented canaries; user consent/revoke/unlink/delete/export trials; policy owner form answers. Source work still PARTIAL separately from physical/Console BLOCKED. No code/permissions changed.

