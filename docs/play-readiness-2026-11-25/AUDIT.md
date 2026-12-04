# Mobile Gaming Streamer — initial Play readiness audit

**Audit date: 2026-11-25 UTC. Verdict: NOT READY.**

This is the initial source/policy audit and remediation plan, not final certification. No production code, signing, permissions or functionality was changed. No commit/push/publication authorized or performed for this mission. Only Google can approve submission.

## A. Executive verdict and scope

Known issues/gates catalogued here: **4 BLOCKER, 3 HIGH, 3 MEDIUM, 2 LOW**. Counts include missing release evidence and owner actions; they are not a claim of 12 proven policy violations. Unknowns are explicitly marked. This is not a completed dependency binary review, legal opinion or physical-device audit.

Read [BASELINE](BASELINE.md) first. Actual checkout HEAD is `e1dc6cb372e28c9e91da9b5d046bc623487db47f`, branch `arena/335c0c6e-mobilegamingstreamer`, with 474 pre-existing changed entries before audit. This differs materially from previous conversation's commit identities. The source fingerprint inventory identifies the inspected worktree, including untracked implementation. No previous CI run certifies this exact dirty tree.

Owner-confirmed known-good remains 0.5.75/code86. Current worktree: 0.5.77/code88. No version bump. Existing 0.5.77 debug APK is an engineering candidate, not a Play artifact or proof of recovery on the phone.

### Build inventory

- Modules: app, scene-engine (packaged internal scene library), rtmp-transport (packaged RootEncoder transport adaptation). Neither library is a downloadable plugin.
- Root build.gradle.kts: AGP 8.13.2, Kotlin/Compose plugin 2.2.20, protobuf plugin 0.9.5, Roborazzi 1.79.0. Java source/target/JVM 17. CI pins JDK17/Gradle8.13; exact compatibility needs build evidence, not inferred from version numbers.
- app/build.gradle.kts: compile/target36, min29, applicationId com.jubersaleem.mobilegamingstreamer, version0.5.77/code88. Debug suffix .debug / -debug. Release uses debug signing; minification false. app/proguard-rules.pro is a placeholder. Resource shrinking not enabled. R8 is not itself a Play policy requirement; changing it risks codec/reflection behavior and requires regression testing.
- No Gradle wrapper found in repository root. Builds currently rely on CI-installed Gradle. Reproducibility concern, not automatic rejection.
- Direct SDKs: Compose BOM2025.10.01, activity1.11.0, fragment1.8.0, lifecycle2.9.4, RootEncoder2.8.1 (RTMP excluded/replaced by internal module), Google auth20.7.0, gRPC1.75.0, protobuf-javalite4.31.1, coroutines1.10.2 in transport. Test SDKs Robolectric/Roborazzi/JUnit/Espresso/UIAutomator/MockWebServer. See each module build.gradle.kts for full declarations.
- Repositories Google Maven/Maven Central/Gradle Plugin Portal/JitPack. No resolved transitive dependency graph, CVE verdict, license approval or native binary inventory established by source declarations alone.
- No checked-in .so/.aar/.jar found by source-tree scan. Dependencies may introduce native libraries. APK and AAB must be inspected for 64-bit and 16KB compatibility. Do not assume Java-only dependency closure.
- Workflow assembles debug/release APKs and a support ZIP. That ZIP is NOT an Android App Bundle. A signed, validated .aab delivery gate is still missing.

## B. Permission matrix

Manifest line references and every component are in [INVENTORY](INVENTORY.md). All below are current source, not merged-release-manifest claims.

| Permission | Exact feature | Essential? | Risk and recommendation |
|---|---|---|---|
| INTERNET | RTMP(S), YouTube/Twitch documented APIs | Yes | KEEP; transport security gate H2 |
| RECORD_AUDIO | AudioRecord microphone and AudioPlaybackCapture | Yes for audio modes | KEEP; deliberate action, runtime grant, revocation/indicator tests required |
| MODIFY_AUDIO_SETTINGS | Audio routing/effects | Justified audio function | KEEP; verify changes restored on stop |
| FOREGROUND_SERVICE | Active broadcast/capture | Yes | KEEP; user-visible work only |
| FOREGROUND_SERVICE_MEDIA_PROJECTION | Broadcast and local scene sharing | Yes | KEEP; per-session OS consent |
| FOREGROUND_SERVICE_MICROPHONE | Physical mic commentary during broadcast | Yes when mic selected | KEEP; while-in-use prerequisites, no autonomous background start |
| FOREGROUND_SERVICE_CAMERA | Optional camera scene | Yes when selected | KEEP conditional runtime type and permission |
| CAMERA | Camera layer preview/composition | Optional core feature | KEEP optional; not required hardware; permission denial must preserve screen streaming |
| POST_NOTIFICATIONS | Status/stop notification on Android13+ | User-visible control | KEEP; denial must not be confused with mic/capture consent; FGS visibility still required |
| SYSTEM_ALERT_WINDOW | Optional floating HUD | Optional | KEEP optional; app must function without it; no permission coercion |
| ${applicationId}.permission.INTERNAL_CONTROL | Signature-authenticated dynamic commands Android10–12 | Internal security | KEEP; verify merged applicationId suffix and all receiver registrations |

BIND_ACCESSIBILITY_SERVICE is a **service protection attribute**, not an ordinary runtime uses-permission. The declared non-tool service creates separate policy review/declaration obligations. Do not label it a granted microphone permission or proof of concurrent mic support.

No source-manifest storage-wide, location, contacts, phone, package-install, QUERY_ALL_PACKAGES, boot or advertising-ID permission found. Check merged dependencies before finalizing.

## C. Foreground service/component matrix

| Component | Type / permissions | User trigger | Notification and Console action |
|---|---|---|---|
| capture.RtmpBroadcastService | mediaProjection; microphone/camera conditionally added | Confirm GO LIVE → runtime audio grant → OS screen picker | Live broadcast low-importance channel, status/Stop; declare each used type and video evidence |
| capture.ScreenCaptureService | mediaProjection | Explicit local scene share | Capture notification; declare projection use and stop demonstration |
| com.arcstream.studio.capture.ScreenCaptureService | mediaProjection | Internal scene shared input | Screen sharing channel, notification; inventory separate implementation and prove ownership/exclusivity |
| overlay.FloatingControlService | No FGS type declared | User enables overlay/show controls | Ordinary overlay service; do not claim it has its own FGS declaration. Prove lifetime tied to user-visible controls/capture and graceful removal |
| capture.MgsMicAccessibilityService | AccessibilityService, protected exported system bind | Separate in-app disclosure → Android Accessibility settings | Not microphone FGS; separate Accessibility declaration if retained |

Activities: MainActivity (only exported app launcher), AudioStudioActivity and YouTubeAuthActivity (non-exported). Debug-only ProjectionProbeActivity/ProjectionProbeService must be absent from release. FileProvider non-exported, grantUriPermissions true; only cache/pipeline-reports directory exposed. No static app receiver declared; dynamic command receivers use NOT_EXPORTED on33+, signature protection on older Android. Dependency-injected providers/receivers unknown until manifest merge.

Background work inventory: owned Handler/HandlerThread, bounded queues, executors and telemetry/reconnect workers; no direct WorkManager/JobScheduler/AlarmManager/boot auto-start found. This does not prove every worker is stopped on each failure. See generated location inventory for all direct matches.

### Streaming dependency map

```
GO LIVE + consent summary (MainActivity:1944–1960)
 → audio runtime permission where needed (MainActivity:4341–4355)
 → Android screen/app selection → projection foreground service
 → MediaProjection callback + ONE VirtualDisplay per owning session
 → SurfaceTexture/OES + EGL owner → per-output scene transform
 → MediaCodec video + PCM mixer/AAC using session clock
 → independent RTMP output / shared encoder fanout according to routing
 → YouTube exact lifecycle confirmation (not socket status)
 → optional HUD (overlay grant) + metrics/API workers
 → Stop / revoke → session-scoped cleanup, notification removal
```

Microphone: RECORD_AUDIO + microphone type + deliberate start. Playback: RECORD_AUDIO + projection, **not** a requirement to activate physical mic. Camera: CAMERA + camera type when active. YouTube: Internet + optional OAuth; manual RTMP should not require OAuth. Overlay: optional special grant, not a streaming prerequisite. Imported scene images/video: document URI access, not whole-device storage permission.

Resize/revoke/rotation failure behavior and dual-output isolation are not physically certified. The previous phone capture regression remains a stability release gate; policy work must not conceal it.

## D. Audio compliance report

- **Physical microphone:** ProcessedMixAudioSource.kt:79–125 prepares separate recorders; SafeMicrophoneManager and VoiceOptimizer provide processing. MainActivity:4355 requests runtime audio permission. BroadcastConsentText.build identifies selected destinations, voice and nearby sounds before confirmed GO LIVE. Full fresh/denied/reauthorization path UI ordering must be tested, not inferred from strings alone.
- **Internal playback:** ProcessedMixAudioSource.kt:120–122 configures MEDIA/GAME/UNKNOWN only, matching documented eligible usages. Requires source's allow-capture policy and same profile. Cannot capture arbitrary protected or voice-communication playback. No recommendation to add privileged usages or bypass source policy.
- **Teammate voice:** not guaranteed. USAGE_VOICE_COMMUNICATION is not eligible playback content. Concurrent recording rules/device implementation may silence commentary when a game owns mic. Accessibility service only creates a manager; no demonstrated API/context-specific mechanism proves additional concurrency. It ignores events and cannot retrieve UI nodes. This is a HIGH review concern, not a proven exploit.
- **Speaker:** mic can pick up nearby speaker sound acoustically where Android permits the mic. That includes bystanders and may duplicate captured game audio. Existing branch may skip AEC/NS on selected speaker route; do not claim universally clean teammate voice or echo cancellation.
- **Mixing:** separate queues/reservoir, PCM16 mixer, voice/game/master processors and SessionMediaClock exist. Need actual Bluetooth/wired/speaker route tests, sample-rate/channel consistency, bounded backlog, A/V drift and duplicate/echo testing on receiver. Audio focus must not disrupt game communication.
- **Background:** continue only valid user-started foreground session with mic indicator and Stop available. Do not restart mic on arbitrary process/service restart. Current source returns START_NOT_STICKY; still test Android14/15/16 while-in-use permissions, screen lock and battery saver.

**Recommended standalone physical microphone disclosure:** “When you start a microphone-enabled stream, Mobile Gaming Streamer captures your voice and nearby sounds and sends them to the destinations shown here. Those destinations may publish or record the audio. You can mute the microphone or stop streaming at any time. Continue to Android’s audio permission request?” Buttons: Not now / Continue. Game-only mode must explain RECORD_AUDIO is needed for eligible playback without implying physical mic activation. Keep Accessibility consent separate.

## E. Restricted feature / WebView report

No direct source instantiation of WebView, JavaScript bridge, downloaded DEX/JAR/APK/native executable loader, installer, updater or shell execution found in the three production modules. Existing references to WebView in comments do not establish a feature. No scraping implementation identified by these searches. Dependencies and final binaries remain to be inspected; absence in a textual scan is not final certification.

Internal modules and locally packaged code are retained. No plugin store or Play Feature Delivery is needed. Do not remove official YouTube API code or replace it with DOM/OCR/accessibility scraping or undocumented endpoints.

If a future WebView is proposed: default deny file/content access, mixed content and JS interfaces, explicit HTTPS/domain allowlist, external browser for other destinations, never proceed on SSL errors; document cookies/auth retention. Currently there is no production WebView to “harden” by adding one.

## F. Findings register (requirement → evidence → correction → verification)

Official source keys are listed below. Locations refer to current worktree.

| ID / severity | Evidence / current state | Requirement / risk | Correction and verification |
|---|---|---|---|
| B1 BLOCKER | app/build.gradle.kts:21–43 release uses debug signing | P6: production signing/upload key must be secured; development signing is not Play-ready | Owner-approved upload key/Play App Signing plan; do NOT change existing lineage silently. Verify cert, non-debuggable release and signed AAB; OAuth must include Play signing certificate |
| B2 BLOCKER | Current 474-entry dirty baseline, no current exact-source release artifact/merged manifest | Reproducible release identity and safe upgrade required | Preserve all work, approve scoped commits, run full exact-source checks. Verify release package/version, manifest/dependencies and install/upgrade |
| B3 BLOCKER | ProductPages.kt:268–318 development privacy draft; no published policy URL/verified legal contact evidence | P2: valid privacy policy in app and listing; accurate retention/deletion/contact | Owner supplies identity/contact/policy hosting; approve actual data map and publish public accessible policy; link in app and Console |
| B4 BLOCKER | No current signed validated AAB or completed Console evidence | P3/P6/P7: submission declarations and artifact required | Build/validate AAB, inspect installed split APKs and SDKs; complete Data Safety, FGS/app access/content rating/target audience and signing setup |
| H1 HIGH | MgsMicAccessibilityService.kt:11–34, XML:2–9, ProcessedMixAudioSource.kt:86–100 | P1: non-tool declaration/disclosure and narrow justified use; benefit and accepted use unproved | Prove supported benefit and policy fit; recommended Play scope excludes optional bridge if unjustified, preserving standard mic/playback/mix. Do not claim all non-tool use forbidden. Tests must ensure no settings prompt/manifest bridge if excluded |
| H2 HIGH | BroadcastConsentText.kt:27 permits selected unencrypted RTMP; custom transport supports RTMP | P2: sensitive data secure in transit. Disclosure is not encryption; no blanket exemption asserted | Plan RTMPS-only public Play profile or justified limited local use with no public cleartext fallback; preserve existing user configuration until migration approved. Test TLS validation, refused downgrade and streaming compatibility |
| H3 HIGH | docs/CRITICAL-CAPTURE-077-DELIVERY.md remaining phone gates | Stability: phone initial/minimize capture reliability and 60FPS/soak unproved | Diagnose traces, correct demonstrated root cause, receiver-test both outputs and lifecycle. No timeout masking or fake LIVE |
| M1 MEDIUM | Dependencies in module build files; no resolved SBOM/security/native proof | P2/P8: developer responsible for included SDK behavior and binary compatibility | Resolve release graph, inspect transitive telemetry/licenses/CVEs/native ABIs/16KB ELF+ZIP; actual Android16 16KB run |
| M2 MEDIUM | YouTubeTokenSupplier / ChatAndroidWiring + DirectQuota / YouTubeLiveStartup | P4/P5: correct scopes, verified OAuth, quota, deletion/refresh and source attribution | Owner confirms Cloud project/consent verification; audit stored API metadata lifetimes and revoke/unlink, ensure polling off when inactive. No hidden fallback or quota-sharding |
| M3 MEDIUM | Three capture-service implementations + optional camera preview | P3: consent/service types/while-in-use per active feature | Test merged manifest, camera preview vs broadcast lifetimes, no competing projection or auto-restart; exercise every permission denial/revocation |
| L1 LOW | No Gradle wrapper found | Build reproducibility | Add verified pinned wrapper only after approved toolchain plan; test CI/local parity |
| L2 LOW | Branding/store assets not audited for owner rights/current claims | P4 and store presentation | Review YouTube attribution, own icon/feature graphic, third-party media licenses, remove unsupported capture/FPS/affiliation claims |

### A–Z coverage disposition

A target: source36 meets retrieved API36 requirement; merged artifact unverified. B/C permissions/timing: inventoried, UI tests pending. D/E audio/projection: retained, source traced, device gates open. F/G FGS/background: declarations traced, Console/device gates open. H overlay: optional; screenshot-visible HUD may enter whole-screen stream, disclose. I/J WebView/network: no direct WebView, RTMP risk above. K/L/M data/privacy/safety: draft below, owner attestation required. N account deletion: no developer account creation found; provider linking alone is not proof of app-account creation—verify complete flows before marking not applicable. O/P OAuth/YouTube: retain documented integrations, external verification needed. Q/R SDK/dynamic code: source inventoried, binaries pending. S branding: owner review. T monetization: no ads/billing SDK in direct production dependency declarations, confirm transitive graph and business model. U stability: phone failures unresolved. V signing: blocker. W/X/Y listing/rating/access: owner/Console tasks. Z regional: owner chooses distribution, child audience and monetization; obtain applicable privacy/consumer compliance review (including India/EU where offered), no invented address or legal status.

## G. Submission preparation

### Foreground service declaration draft

- mediaProjection: “The user chooses an app or display to livestream or preview in scenes. Capture must continue while the user plays the game. An ongoing notification identifies sharing and provides Stop. Capture ends when the user stops or Android revokes consent.”
- microphone: “Optional live commentary and nearby sound for a user-started broadcast; microphone indicator, mute and Stop remain available. No microphone activation solely on boot or background restart.”
- camera: “Optional camera scene layer included by the user in the broadcast; not required for screen-only streaming.” Verify camera preview behavior before submitting this declaration.
- Reviewer video plan: fresh install → disclose recipients/audio → permission grant → Android screen selector → notification/indicator → switch to game → show correct output → mute → Stop → notification removed → deny/revoke demonstration. Use synthetic content and no stream keys in video. Accessibility, if retained, needs its own separate consent/settings/demo and declaration.

### Data Safety working answers — NOT ready to submit

Do not answer “no data collected” solely because there is no developer backend. Evaluate the precise Data Safety definitions/exemptions and each SDK against the final release.

| Data | Local processing/storage | Off-device / retention | Draft purpose and form review |
|---|---|---|---|
| Screen/camera video + chosen media | Capture/composition, scene URI preferences | User-selected streaming provider, may publish/archive | App functionality; video/photos/audio declarations depend content and form definitions; user-initiated sharing exemption must be assessed, not assumed |
| Mic/playback audio | PCM processing, temporary queues | Selected stream endpoints, provider retention | App functionality; optional audio modes; not “always encrypted” while plain RTMP allowed |
| Stream keys/endpoints | Keystore encrypted remembered secrets or process memory | Destination authentication | Sensitive authentication; app functionality; no public logs |
| Titles/channel identifiers/API metadata | Local settings/session state | YouTube documented operations | App functionality/account integration; audit retention/refresh of cached API data |
| Chat and sent messages | Session bus/UI, possible memory buffers | YouTube/Twitch + messages user sends | App functionality, user-generated messages; distinguish user send from automatic reads |
| OAuth tokens | Google access token memory; Twitch vault | Provider auth/revoke | Account management; verify scopes, deletion and telemetry closure |
| Device/build/crash diagnostics | Private bounded local reports/cache | User explicitly exports/shares | No automatic developer collection found in reviewed source; include SDK practices and recipient workflow |

Encrypted in transit: cannot attest globally yet. Deletion: local clear reports/unlink/app-data removal exist; provider-held stream archives are controlled separately. No app-owned account creation found; external provider account creation and any future app signup need scope review. Owner must answer whether data is sold, monetization/SDK changes, audience, data locations, legal retention and support response process.

### Privacy policy draft

Existing accessible in-app ProductPages.kt privacy text is the starting draft, NOT evidence of a hosted compliant policy. Preserve its data descriptions. Final owner-approved document should say:

“Mobile Gaming Streamer captures only the screen/app selected through Android consent and the audio/camera sources the user enables. Live audiovisual content is transmitted to destinations chosen by the user, which may publish or retain it under their own policies. Android/source-app restrictions may exclude playback or voice chat. Optional account links use documented Google/YouTube or Twitch authorization and APIs. Remembered stream keys/Twitch credentials are protected by device Keystore encryption; Google access tokens are held in process memory as implemented. Scene references/settings and bounded diagnostic reports are stored locally. Reports are shared only when the user chooses to export them, subject to verified SDK practices. Users may stop/mute capture, revoke device permissions, unlink providers, clear local reports or erase app data. Provider-held recordings/data require provider controls. [OWNER must supply actual developer identity, private contact method, published policy URL, effective date, retention schedule and jurisdictions.]”

Do not publish bracketed placeholders. Avoid telling users to post sensitive privacy requests on public GitHub issues. Update Accessibility and transport wording to match approved Play scope before release. Policy needs third-party links, YouTube terms/Google policy and provider revocation instructions already partially present in app.

### Owner/Console checklist

- Supply actual developer legal/public identity, private support/privacy contact, hosting URL, distribution countries, intended ages, monetization model and rights to branding/assets.
- Confirm whether package already exists on Play and which signing lineage must be preserved; no keystore/passwords in chat.
- Configure Play App Signing/upload key securely; register resulting Play signing cert with OAuth, not just debug cert.
- Complete FGS declarations/demo, Accessibility declaration if retained, Data Safety with SDK closure, ads declaration and target audience, IARC content rating, app access instructions and any required account-deletion web resource if account creation applies.
- Store assets checklist: app name/short/full descriptions, 512×512 store icon, 1024×500 feature graphic, at least two genuine phone screenshots; confirm current Console format/count requirements before upload. No invented user metrics, LIVE/FPS claims or YouTube affiliation. Optional tablets/other form factors require their own evidence.
- Reviewer access: demonstrate manual RTMP path without mandatory YouTube sign-in; explain optional OAuth and provide legitimate controlled reviewer setup via Console (never public tokens/stream keys). Live destination access and OAuth test/production status must actually work.
- Testing-track eligibility requirements depend developer-account type/creation date; verify in owner's Console rather than assume production access granted.
- Build release APK + signed AAB, bundletool validate/build-apks, install from generated splits, inspect release manifest/SDK graph/secrets/ABIs/16KB alignment, publish hashes as accessible artifacts ONLY after release gates.

## H. Prioritized remediation roadmap

| Phase | Work / root cause | Complexity / dependencies | Acceptance criteria / risk |
|---|---|---|---|
| 0 baseline | Preserve dirty source, architecture/policy inventory | Medium; current report + fingerprints | Owner confirms scope; no discarded work. Current baseline cannot inherit previous CI |
| 1 release policy scope | H1 Accessibility benefit/policy proof; H2 cleartext transport decision | High; device tests + owner approval | Standard mic/game/mix retained; unjustified bridge absent from Play if excluded; TLS destinations work; do not delete existing API |
| 2 consent/privacy | Standalone mic explanation, verify permission ordering, approve hosted policy/data map | Medium; owner identity/hosting | Fresh/denied/revoked flows clear; game-only no physical mic; private support/deletion accurate |
| 3 reliability | H3 capture first-frame/minimize root cause, service ownership/camera permissions | High; phone + receiver + traces | 2min outside game + repeated return, rotations/revoke, independent failure/soak/audio drift pass; no fake frames/LIVE |
| 4 signing/dependency | B1/M1 correct upload signing plan, SDK graph/licenses/CVEs/ABIs | High; explicit signing approval/Console | Preserve update lineage; release certificate registered; final dependency and 16KB checks pass |
| 5 package/reviewer | AAB workflow, release tests, listing/data declarations | Medium/high; all prior gates | Signed installable APK/AAB + hashes, manifest/secret checks, reviewer video, owner submissions |

Each code phase must be independently diff-reviewed, compiled, unit-tested, instrumented, merged-manifest checked and streaming-regression checked. No broad rewrite, timeout masking, blanket permission removal or dependency upgrade is justified by this audit alone.

## I. Evidence and official sources

Source inventory includes all source-manifest components, permissions, notification/runtime permission sites, worker creation, projection/audio entry points, external intent/network locations and credential lifecycle matches. Fingerprints are of actual inspected files, not HEAD alone.

Official sources retrieved/researched this audit:

- P1 Accessibility: https://support.google.com/googleplay/android-developer/answer/10964491?hl=en — non-tool use is not categorically forbidden; separate disclosure/declaration required.
- P2 User Data: https://support.google.com/googleplay/android-developer/answer/10144311?hl=en — actual sensitive data handling, secure transmission, privacy policy and disclosures.
- P3 FGS types: https://developer.android.com/develop/background-work/services/fgs/service-types ; Play FGS policy: https://support.google.com/googleplay/android-developer/answer/16559646?hl=en . Runtime permission/type, user perceptibility/control and declaration obligations.
- P4 YouTube developer policies: https://developers.google.com/youtube/terms/developer-policies — documented access, data handling, attribution; not all sections were fully read in this initial pass, so detailed API-retention legal sign-off remains open.
- P5 Account deletion: https://support.google.com/googleplay/android-developer/answer/13327111?hl=en — app account creation triggers deletion flows; third-party linking needs precise applicability review.
- P6 Signing: https://developer.android.com/studio/publish/app-signing — upload vs Play signing identities.
- P7 Target API: https://developer.android.com/google/play/requirements/target-sdk ; https://support.google.com/googleplay/android-developer/answer/11926878?hl=en — retrieved requirement API36 for new mobile apps/updates from August31,2026. Current source targets36. Recheck at submission.
- P8 Native compatibility: https://developer.android.com/guide/practices/page-sizes — test final native dependency closure. Retrieved material includes a page date after audit date; do not infer a new deadline/extension from it. Compatibility verification remains a release gate regardless.
- Audio capture: https://developer.android.com/media/platform/av-capture — eligible usages/capture policies, same profile, RECORD_AUDIO/projection prerequisites.
- Projection: https://developer.android.com/media/grow/media-projection — per-session consent, projection ownership, resource cleanup.
- Android16 behavior reference to review during remediation: https://developer.android.com/about/versions/16/summary?hl=en . Back navigation, large-screen resizing and FGS behavior need actual tests, not targetSdk-only sign-off.

Sources with future page-update dates are flagged; no later policy deadline is silently substituted for the audit date. Unreviewed policy subsections and Console-specific instructions require follow-up before claiming a complete legal/submission audit.

### Tests actually run in this initial audit

- Automated source Python suite: **117 PASS**.
- Automated duplicate imports: **669 Kotlin files, zero duplicates**.
- No new Android compilation/lint/instrumentation, merged manifest, resolved dependency audit, release APK/AAB validation or physical tests performed on this exact dirty baseline. Local Gradle/Android SDK were not available in the inspected environment.
- Earlier reported CI/24 instrumentation passes apply to earlier stated source/artifacts, not this baseline.

### Separate milestones

Code/build ready: **NOT VERIFIED for current tree**. Technical Android compliance: **NOT VERIFIED**. Policy review: **INITIAL PREPARATION, INCOMPLETE**. Physical testing: **NOT COMPLETE**. Console declarations: **OWNER ACTION / NOT VERIFIED**. Submitted: **NO submission performed**. Google Play approved: **NO approval claimed**.


## THERMAL, PERFORMANCE & DEVICE-SAFETY CRITICAL FINDINGS

**Mandatory public-release gate: NOT READY / physical evidence BLOCKED.** This extends the initial register rather than replacing it. The original 4/3/3/2 counts above exclude the thermal register below. The user reports substantial heating on S25 Ultra; no measured temperature, game frame-time trace or power trace has been supplied. No claim of unsafe battery temperature, processor temperature, thermal damage, software fallback or proven runaway workload is made.

Read [THERMAL-AUDIT.md](THERMAL-AUDIT.md) for the dedicated findings register, exact methods/locations, resource-cost analysis, approved-implementation prerequisites, device tiers, supported-API measurement design and sustained physical test matrix.

Thermal register: **1 BLOCKER, 3 HIGH, 3 MEDIUM findings** (T01–T07). These are release evidence gates and confirmed source-design costs with suspected device impacts, not seven proved causes of the reported heating. No CRITICAL hardware-safety event has been measured. Lack of an app thermal controller does not mean Android's own thermal protection is disabled.

- T01 BLOCKER: sustained device/gameplay/thermal baselines and supported workload envelope missing.
- T02 HIGH: thermal observations are not connected to a device-aware workload policy.
- T03 HIGH: broad continuous-frame classification and short idle wakeups cause unnecessary work opportunities.
- T04 HIGH: full-resolution blur/transition and attached preview composition increase shared-GPU load; synchronous owner can couple deadlines.
- T05 MEDIUM: CPU/audio/scene per-frame allocations need allocation/GC profiling before optimization.
- T06 MEDIUM: requested capability/concurrency is not a sustained throughput budget; mixed output group reuse is limited.
- T07 MEDIUM: long-soak cleanup/reconnect/backpressure and measurement coverage remain unproved.

Source/build/quality unchanged. No thermal implementation or reduction authorized. No physical or emulator thermal measurements performed. Owner approval is required before implementing the proposed remediation architecture.
