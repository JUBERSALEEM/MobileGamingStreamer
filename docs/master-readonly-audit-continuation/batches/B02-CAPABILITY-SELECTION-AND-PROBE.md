# B02 — advertised capabilities, selection and diagnostic measurements

Read-only source investigation,2026-11-25. Entire files listed in ledger entries actually read; no Kotlin/Android test executed. Additional dependencies outside original768 tracked but never added to semantic percentage denominator.

## Actual selection path

MainActivity.encoderEvidence lazy -> EncoderEvidenceReader.read -> individual hardware/surfaceAVC facts -> StreamingProfileSelector.selectAll in buildLiveRouting:2597 and review:2853 -> selected requested.copy per destination -> DestinationRouting.route with separate startupCapabilityProbe lazy -> serialized plan -> service:1990+ firstplanentry -> VideoProfileSelector.build then take(1) if plan present. Thus general old ladder remains code but current planned source path does NOT loop lower rung on prepare failure. Legacy/no-plan allows ladder. No source behavior changed.

VideoCapabilityGate preprobe allSupported legacyBoolean controls selectability, state UNKNOWN remains separate. EncoderCapabilityProbe catches whole codecfilter failure as empty vs EncoderEvidenceReader catches per-entry and filters unreadable codec as false. Reader marks codecListReadable=true even if every candidate fails metadata filter and none returned: CapabilityRules sees empty -> UNSUPPORTED, not UNKNOWN. Therefore reader KDoc “every failure UNKNOWN” is too strong; failing only readable hardware candidate can falsely refuse start. Service independent uses separate listSurface empty -> no hardware encoder refusal too. Suspicion of particular OEM/runtime query failure UNVERIFIED; source mapping PROVEN. Need fake platformfact enumeration distinguishing confirmed noencoder from unreadable candidate; unit first/readable/missing/refusal cases alone don't exercise Android filter.

## Mode behavior and control truth

AUTO prioritizes supported over UNKNOWN then FPS-first; HIGH_QUALITY resolution-first and maxbitrate; PERFORMANCE explicitly30fps<=1080p; CUSTOM rejects non30/60/out-of-range explicitbitrate/unsupported configuration. These are **existing selected mode semantics**, not thermal recommendations or audit changes. Saved profile untouched in selectors; selected may differ. `StreamingSelection.adjusted` compares quality/FPS/orientation only, NOT bitrate, so HIGH_QUALITY default bitrate changes or out-of-range nonCUSTOM normalization may summary as onlySelected; selectedText includes bitrate. UI confirmation must show selected actual detail, not conclude all changes fully disclosed from adjusted flag. Zero bitrate means default allowed evenCUSTOM, not exactzero transmission.

Concurrency uses max reported instance across encoders, NOT per-pickedcodec size/resource allocation. UNKNOWN limit yields NOT_TESTED and starts; no measured concurrent pass state ever produced. Different canvases: chosen.size encoders if ANYdifferentpair, no mixed subgroup reuse. Dedicated cap2 remains elsewhere. Read actual advertised metadata, no initprobes made; effective(init) helper only supplies combination logic, selector stateOf uses advertised directly.

CapabilityRules.SizeRateQuery unguarded maythrow for arbitrary injectable query; actual EncoderEvidenceReader wraps each query so production lambda returnsnull. Test synthetic budget uses pixel product only, not all hardware sizealignment/rate/thermal/game conditions. No40/90fps support inferred.

## Probe actual implementation and overhead

VideoPipelineProbe entire147lines read. Offdefault; resource counters always locked/live; per-stage/lane (4)4096ring lazily allocated on first enabled event; record lock with no IO/logging, clock/duration/age/PTS/queue/explicit bytes only. configure clears samples but keeps resources/captureGeneration. snapshot copies **all capacity arrays of each allocated ring under same record lock**, then filters/sorts outside; proportional fixed capacity rather than visible sample count. Hundreds ofpossible rings; once many touched, report snapshot can allocate substantial temporary memory and hold workers behind copy. Magnitude not measured, cannot call instrumentation zero-overhead. Counters can go negative if callers imbalanced, not clamped; resource map not proof nativeclose successful unless callers sequence honestly.

Important correctness: backwards/non-increasingPTS cumulative counter increments; percentile values filters negative deltas, so negativePTS absent from deltaP95 but counter separately visible. ring `indices 0 until size` works beforefull contiguous writes and fullallslots; truncated reports reduced span at oldest retainedslot. Age/pts must caller compatible clock; helper doesn't enforce. report() documents EGLswap!=hardwareencoded and enqueue!=delivery. Window5or30 only, explicit bitmapallocation count not heap. Probe itself has no auto10min cutoff; owner 5sec/10min bounded recorder separate must be traced, not conflate stage4096ring with120samples recorder. Core diagnostic enabling/dump callers still unread until next source batches.

## Tests actually read

VideoProfileSelectorTest all4functions checks ladderFPS-first/evenportrait/snap45->30; doesn't assert service take(1). EncoderConfigTest all4functions checks Iframe1..4 and status-string starts; no actual codec output/cadence.

VideoCapabilityGateTest all9functions checks Boolean sixcombo/exceptionsfalse/gating/dimensions, not newer tri-state Android partialfilter semantics. StreamingProfileSelectorTest entire484lines: facts fake budget, missing/refusal/yes, init precedence, concurrent max, mode ladder/unknown-vs-supported/bitrate/custom/canvas, allmode validprofile, identical/different/missinglimits, persistence. Assert NEVER concurrentSupported without runtime. No AndroidReader filtering, actual allocation or service runtime proof. BitratePolicyTest all10functions table/clamps/presets/guidance/suggestion; range heuristic not measured device science. CrashReporterTest118lines all10functions synthetic patterns/ring/report tests; no raw transportlog/unknown-unlabelledsecret/UIexport/uncaughthandler installation exception coverage.

## B02-Q01 — MEDIUM source mapping concern (no reproduced device refusal)

Exact source EncoderEvidenceReader.kt:20–40/43–50, CapabilityRules.advertised in StreamingProfileSelector.kt:92–103; production callers MainActivity:182/2597. Reader distinguishes only overall list queryfailure, discards unreadable candidates as nonhardware via caught false, so readablelist/no survivingcodec translates definiteUNSUPPORTED. Impact potential false refusal under codecmetadata exception; not true hardware capacity conclusion. Confirm fake Androidcodecmetadata throwing ononlycandidate and verify UI refusal, disprove by explicit fallback mappedUNKNOWN downstream (not found in reviewed path; separate UIprobe can showUNKNOWN but not override selectionreport). Tests synthetic DeviceEncoderEvidence missinganswer cannot cover filteredcandidateabsence. RelatedR17. Retain OPEN with remaining full routing/UI predicate review; no remediation implemented.

## Next source boundaries

DestinationProfile/validation/routing/plan encode-decode grouping, then exact OutputPipeline hardwareconfiguration/codec state+delivery. Android toolchain and phone absence do not block those reads.
