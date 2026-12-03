# Semantic review notes — explicit inspected scope

FULL CONTENT REVIEW = complete relevant file logic inspected at source scope; **not** production-runtime verification or exhaustive dependency closure. PARTIAL methods leave other meaningful changes open. No automated token evidence upgrades a path to reviewed.

## `app/build.gradle.kts` — FULL CONTENT REVIEW

- Purpose/behavior: Module declarations reviewed completely: AGP/Kotlin root or module plugins/dependencies/SDK/JVM/variants/signer/tests/proto; no build executed.
- Callers/runtime/relationships: Gradle configuration production/test source participation; source graph not resolved graph.
- Production scope: Build/configuration or tooling, not automatically app runtime
- Risk/tests/missing tests: Exact resolved artifacts/merged manifest/toolchain/R8/packaged native/signature absent; no production passing build claim.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `app/src/main/AndroidManifest.xml` — FULL CONTENT REVIEW

- Purpose/behavior: Appsource manifest service/activity/provider/permission declarations read completely; other module manifest only partial.
- Callers/runtime/relationships: Android package source manifest merger; actual SDK merge not available.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: OS/API typedFGS/receiver/exported permission behavior needs merged manifest+runtime, not source parse alone.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: acknowledgeGoLiveTap/provisionDirectYouTube/consent/handoff relevant methods traced.
- Callers/runtime/relationships: Launcher selectedscene/permissions/provider provisioning toFGS.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: LargeUI/metadata/profile/persistence diffs not exhaustive; useraction callpaths not all traced.
- Additional limited symbol references (not type-resolved): `app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/SmokeLaunchTest.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ActivityWiringStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ArenaIndependentDestinationsStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/PhaseMStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/PhaseNStructureTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureOwnership.kt` — FULL CONTENT REVIEW

- Purpose/behavior: CaptureOwnerGate.acquire/release synchronizes process owner and ticket; stale release cannot free next owner. DESIGNER/DIAGNOSTIC/BROADCAST share gate.
- Callers/runtime/relationships: MainActivity preview handoff; capture services acquire/release; no OS-wide guarantee.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Stale/double release and rapid handoff; CaptureOwnershipTest; actual all service callsites still need coverage.
- Additional limited symbol references (not type-resolved): `app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/scene/LocalSceneDesignerServiceTest.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MgsApplication.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ScreenCaptureService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/ReferenceSceneStudio.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureOwnershipTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/RealtimeAndCaptureOwnershipStructureTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: start/setup/VD/render/resize/per-outputstop/release traced; shared producer, serial EGL, terminal capture gate.
- Callers/runtime/relationships: Service independent route -> OutputPipeline/renderer/preview/audio.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Remaining all callbacks/transitions/bitrate/error diffs need full semantic review; race/deadline/driver stall hypotheses.
- Additional limited symbol references (not type-resolved): `app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/capture/IndependentProjectionStartupTest.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputPipeline.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/SessionLifecycle.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ArenaIndependentDestinationsStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/AudioSequencingTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/IframeIntervalPerOutputTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureResizeRegressionTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputAggregate.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: ANYlive/anyalive N-output aggregation/health/status formatting inspected.
- Callers/runtime/relationships: Service shared route; independent sessionOverall hasdifferent ALLlive contract.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Full caller mapping/STOPPED+DEGRADED tests and UI partialtruth not exhausted.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DeliveryHealth.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ExtraOutputSlot.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/ArcDestinationListView.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/ExtraOutputSlotTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/OutputAggregateExtrasTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/OutputAggregateTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DeliveryHealthTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputPipeline.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Hardware configure/start drain, CSD/keyframe/backlog/generation gates, socket configure/release traced.
- Callers/runtime/relationships: DualOutputEngine outputs, local RtmpClient queues, pooled upstream common.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: All lifecycle/locks/exception diff not fully reviewed; dead socket/audioenqueue/TLS/cancel race tests pending.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputPipelineTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/IframeIntervalPerOutputTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/RealtimeAndCaptureOwnershipStructureTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/PipelineLifecycle.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Transitions/reconnect/stateaggregation and errors read; output firstheader truncated, not full-file guarantee.
- Callers/runtime/relationships: IndependentDual pipeline set/sessionoverall extension.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Existing beginReconnect permitsSTARTING despite staleKDoc; test all state/failure/cancel conditions.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputReconnectPolicy.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/SessionLifecycle.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputPipelineTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DualStartupRulesTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/PipelineMediaGateTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/OutputReconnectTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/PartialFailureReportingTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: create/start/mixLoop/stop traced: source/DSP preserveSpeaker, bounded queues/reservoirs/sampleclock.
- Callers/runtime/relationships: Service buildAudioSource, sharedAAC/output callbacks.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Remaining VoiceOptimizer internals/caller modes/all changed diff; physical silencing/routes/drift,117sourceguards not execution.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioPages.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/AudioSequencingTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/PhaseNStructureTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Directcontrol/stats/completion/reauth/FGSmask/audioBuilder/native route/cleanup callsites traced.
- Callers/runtime/relationships: Mainactivity serviceentrypoint and session engines/provider workers.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Large4000+line fullsemantic diff incomplete; route-specific concurrency/permission/state restoration tests needed.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupSessionGate.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeDirectApi.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ActivityWiringStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ArenaIndependentDestinationsStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/IframeIntervalPerOutputTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureOwnershipTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/SessionLifecycle.kt` — FULL CONTENT REVIEW

- Purpose/behavior: PipelineSet.sessionOverall: all required LIVE -> LIVE, after startup anyLive -> PARTIAL. DualSessionGate generations reject old sessions; callbacks check gate.
- Callers/runtime/relationships: Dual engine callbacks into RtmpBroadcastService; different shared OutputAggregate semantics preserved.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Check gate invalidation at every teardown; SessionLifecycleTest, stale callbacks; physical source failure cannot be proved pure tests.
- Additional limited symbol references (not type-resolved): `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/SessionLifecycleBehaviorTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/SessionLifecycleTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/VideoSourcePolicy.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Explicit scene/layout selects SceneSource; pristine default count-only skips legacy compositor; noframe policy allows one ScreenSource fallback without confirmed output.
- Callers/runtime/relationships: Activity/service source choice; legacy path distinct ReferenceSceneSource.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Fallback can lose requested scene functionality; exact eligible configuration/runtime parity and audio-onlyconfirmed suppression need tests.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ActivityWiringStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/VideoSourcePolicyTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/ServiceWiringStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/scene/SceneScreenLayoutTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Prefs/vault/token supplier/cache/generation/revoke and manager construction source traced; outputs initially truncated, remainingtail not full.
- Callers/runtime/relationships: Activity/overlay managerstart, Play authorization/direct provider sharedtokens; gRPC bydefault.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Complete buildertail/account/UI integration not exhaustive; revoke async best effort and five minute cache evidence.
- Additional limited symbol references (not type-resolved): `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatBindingLatchTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeConnectingStructureTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatBackoff.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Pure exponential2sec->60sec plus caller jitter; unbound unresolved chat idle10min.
- Callers/runtime/relationships: YouTube/Twitch provider retry loops; API attempts remain real calls.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Zero/large attempts and jitter overflow edge; no actual network quota guarantee.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRecoveryPolicy.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatCoreTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRecoveryPolicyTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatQuotaLedger.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Pacific DST-aware day key, persisted day:spent, cap guard positive cost.
- Callers/runtime/relationships: Chat/DirectQuota wrapper share type but separate slots; local estimate only.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Int overflow cost/spent possible from public input, currentsmallconstants; negative ledger rejects; no global multi-device quota guarantee.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectQuota.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeSessionTelemetry.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatCoreTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatQuotaLedgerTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/QuotaAccountingTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRecoveryPolicy.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Quota/auth/ended/disabled precedence; explicit chatnotfound up to3 re-resolves; unexplained404 terminal; gateway backoff.
- Callers/runtime/relationships: YouTubeChatProvider REST/stream error handling.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Backoff cases include shape errors; test exact serverreason/meta and bounded resolution; no current Kotlin execution.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRecoveryPolicyTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeBroadcastResolveTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatEndpointTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: hostgates/sessioncounts/startAll/stopAll/enabled/grant revival reviewed.
- Callers/runtime/relationships: UI/overlay -> persisted provider workers, binding futuremanager.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Remaining managerqueue/unlink account generation paths/diffs incomplete; returned-toUI automaticoptional calls.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeAuthActivity.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatController.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/accounts/AccountLinkState.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatInteractiveCompletionTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManagerTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeSendRateTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/HttpTransport.kt` — FULL CONTENT REVIEW

- Purpose/behavior: HTTPS-only production, no redirectfollow,15sconnect20sread,1Mchar body cap; loopback enabled only explicit test seam.
- Callers/runtime/relationships: YouTube/Twitch HTTP fakes/wiring; AuthorizedYouTubeTransport delegates.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: readCapped decodes chunkUTF8 independently/truncation may return malformed JSON; returnnull on errors prevents raw logging; Unicode chunk boundary/bodycap tests missing.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatApi.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/AuthorizedYouTubeTransport.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectProvisioning.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStats.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeDirectApi.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: runLoop/identity/resolve/stream-orREST/outbox/authunlink/quota paths traced.
- Callers/runtime/relationships: ChatSessionManager+wiring+official API/gRPC+shared ledger.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: All1300+line auth/race/recovery implementation not fully reviewed; automaticenabled calls require explicit globalAPI boundary.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/TwitchChatProvider.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeAuthActivity.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatInteractiveCompletionTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRecoveryPolicyTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeAuthFlowTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations/DestinationProfile.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Validation dimensions/rate/codec/audio/range/crop and sameOutput matching read;sceneId included.
- Callers/runtime/relationships: DualOutputPlan/DestinationRouting/encoder admission.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: All persisted migration/defaults/classbody diffs not reviewed; fps>0 validation snaps invalidrates, UI/rawlabel mismatch test needed.
- Additional limited symbol references (not type-resolved): `app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorPixelTest.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppShell.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StartupGuide.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StartupPipelineDialog.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/StudioPages.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DestinationRouting.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectQuota.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Control600/stats400 separately guarded, same-day cappedzero refund, Pacific day via shared type.
- Callers/runtime/relationships: Activity/service prefs source-local ledger, not project usage.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Current docs60sec vs actual300sec stats stale; quota errorrefund unsupported; caller atomic persistence/concurrency review incomplete.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ActivityWiringStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/ServiceWiringStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/DirectQuotaReserveTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/QuotaAccountingBehaviorTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/QuotaAccountingTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStats.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: HTTPfetch/spend/refund/optional parsedviewer/like/actualstart/actualend seen; parserlasttail truncated.
- Callers/runtime/relationships: Service optionalstatsworker; quote stale comments not actualcadence.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Full iso parser and provider assertions stillneedreview; unknown timestamps and array/schema errors.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeSessionTelemetry.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DirectSpendReserveSourceTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/PhaseNStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStatsBackoffTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStatsTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeSessionTelemetryTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeDirectApi.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Request methods/endpoints/COSTs/insert audience/parseStream inspected; official APIcontrol layer.
- Callers/runtime/relationships: DirectProvisioning/YouTubeLiveStartup/Chat provider/service completion.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Full parser/error-body/all schema paths not fully reviewed; madeforkids hardcode and KDoccost mismatch noted.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/BroadcastMetadata.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectProvisioning.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeLiveStartup.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeLiveTransitionPolicy.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DirectStopCompletionStructureTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: currentMessageCount/liveSince/fps and ticker callsites traced.
- Callers/runtime/relationships: Overlay dashboard commandReceiver/providerBus/service broadcast.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Largeview/UI/drag/permission/lifecycle diff not reviewed; localcount and aggregateFPS semantics gaps.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatCardsController.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatController.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/ArenaIndependentDestinationsStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/PhaseNStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatIsolationStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/ArcOverlayRenderTest.kt`

## `app/src/main/res/xml/mgs_mic_accessibility_service.xml` — FULL CONTENT REVIEW

- Purpose/behavior: non-tool/falsewindowcontent/window-state100ms subscription metadata matches service intent.
- Callers/runtime/relationships: Android system binding+manifest metadata reference.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Disclosure/data/events must remain accurate; verify actual Settings behavior+Console approval.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureOwnershipTest.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Tests named for ownership gate; corresponding source gate completely reviewed, assertions only partially inspected.
- Callers/runtime/relationships: Unit test only; no APK production entrypoint.
- Production scope: Tests only, not production runtime
- Risk/tests/missing tests: Need complete assertion/diff review; no test executed Kotlin.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `build.gradle.kts` — FULL CONTENT REVIEW

- Purpose/behavior: Module declarations reviewed completely: AGP/Kotlin root or module plugins/dependencies/SDK/JVM/variants/signer/tests/proto; no build executed.
- Callers/runtime/relationships: Gradle configuration production/test source participation; source graph not resolved graph.
- Production scope: Build/configuration or tooling, not automatically app runtime
- Risk/tests/missing tests: Exact resolved artifacts/merged manifest/toolchain/R8/packaged native/signature absent; no production passing build claim.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `scripts/check_duplicate_imports.py` — PARTIAL SOURCE REVIEW

- Purpose/behavior: main app+scene duplicate import check read and executed669/0; extra helper beyond main partly read.
- Callers/runtime/relationships: CI/sourceverification script only,notAPK.
- Production scope: Build/configuration or tooling, not automatically app runtime
- Risk/tests/missing tests: Complete helper/CI callsites/diff review pending; not compile/linkproof.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `settings.gradle.kts` — FULL CONTENT REVIEW

- Purpose/behavior: Repository order Google/MavenCentral/JitPack,FAIL_ON_PROJECT_REPOS,3includedmodules; plugin repos.
- Callers/runtime/relationships: Gradle settings evaluation; no dynamic module loader.
- Production scope: Build/configuration or tooling, not automatically app runtime
- Risk/tests/missing tests: Host access not available for resolution; verify actual metadata/variant exclusions later.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/PermissionDisclosures.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Structuraltests verify consent strings/version/time and AppShell choices; exact visual/fulltext review incomplete.
- Callers/runtime/relationships: MainActivity gate/appshell dialogs.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Full UI source/content semantic/legal review required; sourceguards not permission runtimeproof.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/AppShell.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureFrameGate.kt` — FULL CONTENT REVIEW

- Purpose/behavior: 10sec capture absence, separate initial vs post-resize based everCaptured; no retry method.
- Callers/runtime/relationships: Dual renderLoop only; shared source uses its own4sec check.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Boundary10s, beforefirst/afterresize tests; no root cause identified by timeout alone.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureFrameGateTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DeliveryHealth.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Transport failure maps FAILED; publish accepted video older10sec DEGRADED; lowpressure retained publishing; others CONNECTING.
- Callers/runtime/relationships: Service primary/secondary outputs; not authoritative captureState recovery.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Nullable stats return base; no acceptedpublish/video progress does not repair upstream falsecapture signal; fakeclock/audioonly tests.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DeliveryHealthTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DirectSceneGlRenderer.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: draw/render/background/texture/target/release hot path reviewed;9tapblur and transition buffers, per-output bitmap ownership.
- Callers/runtime/relationships: Native dual/shared/preview renderer.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Every shader/quad math/importedprovider diff not fully reviewed; pixelparity/cache/fence/retirement tests pending.
- Additional limited symbol references (not type-resolved): `app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/capture/DirectSceneGpuTest.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/NativeScenePreview.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/scene/LocalSceneDesignerTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/NativeScenePreview.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Registry retains SurfaceTexture/Surface references; epoch prevents stale capture publish; optional monitor borrows current EGL, own compositor and swap, restores previous current surfaces finally.
- Callers/runtime/relationships: Dual render loop and shared ReferenceSceneSource after output presentation, UI attach/detach request/draft.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Blocking monitor couples shared owner; exception closes surface not destination; refcount/detach/EGL fail and receiver pacing tests needed.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/ReferenceSceneStudio.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/SharedNativeCaptureSessionTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputFrameClock.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Per-output phase/pending frame,1ms max early slack, skip missed deadlines and no catchup burst; wait clamped1–8ms.
- Callers/runtime/relationships: DualOutputEngine and ReferenceSceneSource use same clock but pass different freshness conditions.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: 90/144Hz/deadline/repeat fakeclock tests; source code cannot prove60receiverFPS or wake cost.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/MultistreamCadenceTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/OutputClockIsolationTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/RealtimeAndCaptureOwnershipStructureTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputReconnectPolicy.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Only recoverable transport retry,5/outage,20sec timeout, exponential2/4/8/16/30sec; no endpoint change.
- Callers/runtime/relationships: DualOutputEngine recovery scheduling; PipelineLifecycle recovery reset on media.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Repeated realLIVE resets budget so not whole-session5; fake-clock max/backoff/auth/stop tests plus receiver impairment.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/PipelineLifecycle.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/OutputReconnectTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/Pcm16FrameReservoir.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Bounded interleaved PCM FIFO keeps packet tails, drops complete frames on overflow, zero-fills missing samples; same file PcmSampleClock cumulative sample timestamp/skip.
- Callers/runtime/relationships: ProcessedMixAudioSource mixed100Hz path; shared session audio timestamp convention.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Channels1/2, variable packet length/overflow/underflow/sample-rate rounding; receiver drift and dropped-sample telemetry absent.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProcessedMixAudioSource.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/Pcm16FrameReservoirTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/SessionMediaClock.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Video monotonic epoch subtraction+FramePacing.nextPresentationNs, follows AAC relative convention.
- Callers/runtime/relationships: Dual renderLoop and ReferenceSceneSource presentation timestamps.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Epoch below0/same timestamp monotonic tests; actual library AAC startTime/drift not runtime verified.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/SessionMediaClockTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/GrpcYouTubeChatStream.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Official StreamList method TLS, retrydisabled,2MiB inbound cap,1response queue with flow control; generation rejects closed callbacks; terminal typed errors.
- Callers/runtime/relationships: ChatAndroidWiring factory -> YouTubeChatProvider when enabled; no implicit REST switch from nonnull adapter.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: RESOURCE_EXHAUSTED maps quota terminal; token/page continuity/close/channel thread lifetime; inprocess gRPC tests not run.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatAndroidWiring.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/GrpcYouTubeChatStreamTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/AuthorizedYouTubeTransport.kt` — FULL CONTENT REVIEW

- Purpose/behavior: One401 refresh total per wrapper, replaceAuthorization header, reserve retry, no timedout insert retry; form posts delegated.
- Callers/runtime/relationships: MainActivity Direct provisioning injectable HttpTransport; token supplier drop/silentrenew.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: One401 across multi-operation wrapper/auth failure/refused retry; no user token logs; mock transport request count tests.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/AuthorizedYouTubeTransportTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeLiveStartup.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Exact broadcast read then exact bound ingest; in-progress only read; legal transition cadence30s max3 per state; reread after write; providerLIVE only.
- Callers/runtime/relationships: Service startDirectLiveVerification worker, session ownership/spend/settle injected.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Quota fatal unless429/rate retry classification; cancellation after reservation may count without wire; unit mocks for read/write/reread/budget/timeout, live project timing absent.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeLiveStartupTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeSessionTelemetry.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: stats modes/zero initial/Manual quota retry, discovery helpers productioncaller absent, ledger role traced.
- Callers/runtime/relationships: Service stats worker; defaults/retry branches matter independently from helper comments.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Remaining ledger cost aggregation/encode-day/time/test assertions need semantic review; Cloud usage not authority.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStatsBackoffTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeSessionTelemetryTest.kt`

## `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: Sessioninitialize/tick/cleanup/stop traced,4sfirst/resize gate,clock.take(now,true), shared native context+preview.
- Callers/runtime/relationships: Service shared ReferenceScenes source -> librarySurfaceTexture.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Top-level init/start and all lifecycle diffs not exhaustive; new unconditionalcomposition finding.
- Additional limited symbol references (not type-resolved): `app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/scene/ProjectionCapturePixelTest.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/ServiceWiringStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/StreamingLifecycleStructureTest.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/scene/LocalSceneDesignerTest.kt`

## `app/src/main/res/xml/pipeline_report_paths.xml` — FULL CONTENT REVIEW

- Purpose/behavior: FileProvider cache-path limited pipeline-reports, no rootfiles wildcard.
- Callers/runtime/relationships: Manifest nonexported provider grant URI for explicit share.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Path traversal/canonical symlink/grant/revoke tests needed; actual cache content secrecy not guaranteed by narrowpath.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `rtmp-transport/build.gradle.kts` — FULL CONTENT REVIEW

- Purpose/behavior: Module declarations reviewed completely: AGP/Kotlin root or module plugins/dependencies/SDK/JVM/variants/signer/tests/proto; no build executed.
- Callers/runtime/relationships: Gradle configuration production/test source participation; source graph not resolved graph.
- Production scope: Build/configuration or tooling, not automatically app runtime
- Risk/tests/missing tests: Exact resolved artifacts/merged manifest/toolchain/R8/packaged native/signature absent; no production passing build claim.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt` — PARTIAL SOURCE REVIEW

- Purpose/behavior: connect/urlparse/socketselection/auth challenges/readfailure/rawlogs/reconnect inspected.
- Callers/runtime/relationships: All ordinary appRTMP routes use intended local patched transport.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: AMF parser+every command/control diff/races not exhausted; actual packaged common socket unavailable.
- Additional limited symbol references (not type-resolved): `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StreamConnectionPolicy.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt`, `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputPipeline.kt`, `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/MultiStreamStructureTest.kt`

## `rtmp-transport/src/main/java/com/pedro/rtmp/utils/socket/TcpSocket.kt` — FULL CONTENT REVIEW

- Purpose/behavior: Local thin delegation of all read/write/connect/close to common StreamSocket; host flag/certs passed at construction.
- Callers/runtime/relationships: RtmpClient non-tunneledJAVA/KTOR, exact common resolvedbinary unavailable.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: No local hostname secondcheck; test full negativeTLS chain, buffer/error cancellation in dependency.
- Additional limited symbol references (not type-resolved): `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt`

## `rtmp-transport/src/main/java/com/pedro/rtmp/utils/socket/TcpTunneledSocket.kt` — FULL CONTENT REVIEW

- Purpose/behavior: HTTP(S)POST tunnel paths/open/idles/send/close,10packet batches,5sectimeouts,readBytes uncapped,URLlog,default redirect behavior.
- Callers/runtime/relationships: RtmpClient tunneled schemes, appmain validation rejects other schemes but all imports not fullyclosed.
- Production scope: Conventional src/main source; exact final release reachability requires merged/build evidence
- Risk/tests/missing tests: Response size/redirect/log/close concurrent writer tests; distinct HTTPS verifier not direct disabledflagbug.
- Additional limited symbol references (not type-resolved): `rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt`

## `scene-engine/build.gradle.kts` — FULL CONTENT REVIEW

- Purpose/behavior: Module declarations reviewed completely: AGP/Kotlin root or module plugins/dependencies/SDK/JVM/variants/signer/tests/proto; no build executed.
- Callers/runtime/relationships: Gradle configuration production/test source participation; source graph not resolved graph.
- Production scope: Build/configuration or tooling, not automatically app runtime
- Risk/tests/missing tests: Exact resolved artifacts/merged manifest/toolchain/R8/packaged native/signature absent; no production passing build claim.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

## `scripts/verify_scene_engine_upstream.py` — FULL CONTENT REVIEW

- Purpose/behavior: Pure manifest/path/hash verification incl moduleconfinement,duplicates,explainedadaptations,missingfile; executed49exact16adapted.
- Callers/runtime/relationships: CI/manualpython checker noAPK runtime.
- Production scope: Build/configuration or tooling, not automatically app runtime
- Risk/tests/missing tests: Known authoredmanifest integrity not semantic/vulnerability assurance; source fixture tests pass.
- Additional limited symbol references (not type-resolved): See route note; no extra token evidence

