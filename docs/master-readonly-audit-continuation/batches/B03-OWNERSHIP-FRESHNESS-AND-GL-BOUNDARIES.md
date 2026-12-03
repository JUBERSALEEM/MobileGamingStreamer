# B03 — capture epoch, native completion, scene buffers and delivery witnesses

Entire helper implementations and named tests read2026-11-25; production calls followed into shared source/service and independent engine/drain. No build or test execution.

## Correct ownership boundary vs designer gap

ResourceCompletion atomicclaim shares exact future/fault across synchronous/asynccallers; rejected executor exceptional, no retry. awaitWorkerExit joins indefinitely except selfjoin refused; restores interrupt only after workerexits. withFrameLease always release and retains original error with suppression. CleanupSteps attempts all, propagates aggregatefailure. CaptureOwnerGate.releaseAfter only releases onsuccessful future, uncertainty retains lease. Mainservice releaseCaptureOwnership:3768+ joins pendingShared/pendingDual with allOf and releaseAfter; designer B01-F02 ignores corresponding future, so cannot generalize correct mainservice discipline to designer.

ResourceCompletionTest all9methods uses realthreads/fakeexecutor/latches to assert once/fault/rejectedsubmission/leaseexception/order/interrupt/gateretention. Does not execute Androidnative stop. The designer service does not call this releaseAfter helper and thus those tests cannot closeF02.

CaptureEpoch synchronized tokencheck+mutation prevents oldProgrammeCapture registry overwrites. ProgrammeCapture class in ProgrammeRenderer.kt wraps ScreenFrameProducer, callbackidentity+generation+epoch; stopCompletion re-start guard and epoch.end onfuturecomplete. Doesn't stop projection, ownedhost. Source grep productionProgrammeCapture constructor references not found in current directOES routes; class not simply excluded because legacy/instrumentation/libraryusers exist. Localdesigner registry doesn't use CaptureEpoch; callbacks produceridentity mostly fence, resizecallback exception notedB01.

## Freshness facts, not publication inference

CaptureSizeMailbox latest positives overwrite underlock; per-session allocated, takeclear. CaptureTextureTransform implements columnmajor producer*crop, forbidsalias; callers OutputGlProgram/legacySceneCompositor. OutputOrientationContract validates actual visiblecropwidth/height+rotation0, not profilestring or swappedmetadata. OutputPipeline format branch calls it, error reportdrain death.

OutputProgressWatchdog compares transport generation and **any bytes** every5sec forLIVEoutputs;30sec unchanged -> transportLost. Anydifference (even counter decrease) rebaselines. Audioonly byteprogress means no transportstall here; freshvideo health must separate. Test “12hours” is simulated loop, not physical soak. Onehelperinstanceperoutput isolates counters, scheduler and nativeGL still shared.

KeyframeCadence2secmedia-time IDRrequest, retry1sec if no observedIDR, warninggap4sec. No frame means no call/request, does not fix capturestall. Actual codec setting iframe1..4 still supported but watchdog uses hardcoded2sec: can request earlier than user3/4sec interval. Current shared/independent callers both use it. Need explicit desiredI-frame/watchdog contract, request!=actual IDR, counters/actualoutput test not only config.

LiveBitrateRetune loops allprofiles one requested bitrate clamped perprofile; exceptions contained peroutput and only accepted boolean reported. It's globalmanual action acrossdestinations, NOT independent userspecificperoutput knob or thermalcontroller. Callbackserial so hung retune can delay siblings despite thrown exceptionisolation; actual native setParameters behavior unmeasured.

## CPU canvas and OES render paths distinguished

ProgrammeRenderer resolves screenbitmap and allsources once into Frame/FrameKey including generationIds, references live throughdraw; preparealways allocates plans/maps/lists (cachecomparison is downstream), Canvascompositor release. Preserves retained static screenbitmap regardlessage (commentexplicit); local statusSTALEconstant isn't enforced here. Missingcurrent image invalidateskey; transitions outgoing/upcoming capturedsame snapshot. NativeScenePlan resolves same scene geometry with screenAspect vs other source aspects, dependent model/content funcs still unread. DirectSceneGeometry each quad allocates8floats, top-left->NDC, rotation/scissor; actualGL caller uses function. Size0/NaN no helperguard; suppliedtargets ordinarilypositive, caller/modelvalidation still requires proof.

DestinationSceneGlRenderer fullsource read. Oneperoutput target texture/SurfaceTexture/Surface/HWCanvas/compositor/gate; callbacks onHandlerThread signal gate. pendingmax1, late latch before newsubmit, deadline2sec, retains oldcompletedframe while pending. lockHardwareCanvas/unlock/updateTexImage can block sameowner; no universal siblingisolation proof. SceneBufferGate callbacks afterclose ignored; signalbeforesubmit retained. repeated signalcoalesces; only oneoutstanding preventsqueuecatchup assumption. dispose/release not CleanupSteps: first nativeexception can skip laterobjects; current engine uses DirectSceneGlRenderer, no productionconstructor call for DestinationSceneGlRenderer found by sourcecallsearch. Thus historicalHWUIpath not current nativebroadcastcost, but **FULL REVIEW, not excluded**.

OutputGlProgram fullsource drawsOES or2D, composerproducerUV; clearsfullviewport then placements; shader success requirescompile/link and programrelease. Source failure gap if onlyone shader compiles: build returnsfalse before deletingother valid shader (no observedGLleak); contextteardown mayreclaim. Capture/codecdriver runtime unknown. No blind “tiny/stateless” inference fromKDoc.

## Independent LIVE witness unresolved question

OutputPipeline.drain:533 condition sentVideoFrames>0 && bytesSend>0 aftervideoenqueue invokes onMediaSent(current). LocalRtmpSender increments videoFramesSent BEFORE sendVideoPacket; bytesSend includes audio. Therefore these two cumulativecounter predicates are not exact same “successfulvideo write” witness. Need follow deliveryStats successfulPacketWrite keyframe/CSD vs enginecallback/healthoverlay before promoting independentLIVE claim. Existing per-output DeliveryHealth can degrade later10sec, doesn't retroactively make exactfirstmedia predicate true. Source conditions traced, no reproduced falseLIVE; queuegeneration/order matters. Next batch wholeOutputPipeline+MultiRtmpStream/localDeliveryStats and tests; do not equate encoded, enqueue, attemptedwrite and receiverframe.

## Tests read and actual limits

OutputProgressWatchdogTest4methods countergeneration/30sec/simulatedhours/separatesiblings only. SceneBufferGateTest4methods onestanding/earlysignal/deadline/closedoldcallback; doesn't exerciseHWCanvasblocking. LiveBitrateRetuneTest3functions clampboth/exceptionone/none; nativeack notemitted measured. CaptureTextureTransformTest3matrices identity/flip/quarterturn; noactualSurfaceTexture/OEM. OutputOrientationContractTest2functions geometryrefuse + persistence/selector/route/wireplanorientation with injectedtruecapability, not actualencodedcrop/rotation. DirectSceneGeometryTest3 pixelcoordinates/scissor+90rotation only. CaptureEpochTest3includes actual concurrentwriter/resetlock but nativecapturethreadnotexecuted. No Android assertions run.

## Source next

Full OutputPipeline/MultiRtmpStream/DeliveryStats write counters and callbackgeneration; DirectSceneGlRenderer full remaining shaders/resources; DestinationProfile fullvalidation/routing/plan decode; mainservice allstate callbacks remain partial. No external gate blocks these source reads.
