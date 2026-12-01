package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Automated regression tests for streaming-lifecycle OWNERSHIP properties
 * that JVM unit tests cannot reach by instantiation (Activity/Service are
 * Android classes and this repo runs no instrumentation suite in CI).
 *
 * Each test asserts a structural property of the shipped sources: if a
 * refactor reintroduces an Activity-coupled stop, task-removal stop, or
 * session-ordering violation, the suite fails instead of silently
 * regressing. Sources resolve under both runners: Gradle unit tests run
 * with the module dir as working directory (`src/main/...`), the local
 * harness runs from the repo root (`app/src/main/...`).
 */
class StreamingLifecycleStructureTest {

    private fun source(relativeMainPath: String): String {
        val candidates = listOf(
            File("src/main/$relativeMainPath"),
            File("app/src/main/$relativeMainPath")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "lifecycle structure test cannot find $relativeMainPath " +
                    "(tried ${candidates.joinToString()}); never silently pass"
            )
        return file.readText()
    }

    /**
     * Module-level files (Gradle runs with the module dir as CWD, the
     * local harness from the repo root). Never silently passes.
     */
    private fun moduleFile(name: String): String {
        val candidates = listOf(File("app/$name"), File(name))
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "lifecycle structure test cannot find $name " +
                    "(tried ${candidates.joinToString()}); never silently pass"
            )
        return file.readText()
    }

    private fun service(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt")

    private fun activity(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt")

    private fun manifest(): String = source("AndroidManifest.xml")

    private fun sceneSource(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneSource.kt")

    /**
     * R1: the old single scene page is decomposed into the studio/
     * package — structural pins now read the whole UI tree
     * (concatenated). WHAT is asserted never changed, only the
     * locus widened from one file to the package.
     */
    private fun studioUi(): String {
        val candidates = listOf(
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/studio"),
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio")
        )
        val dir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("studio structure test cannot find studio/")
        return dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .sortedBy { it.path }.joinToString("\n") { it.readText() }
    }

    private fun compositorGl(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt")

    private fun imageLoader(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneImageLoader.kt")

    private fun videoPlayer(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneVideoPlayer.kt")

    /** Body of the first function whose declaration contains [marker]. */
    private fun functionBody(src: String, marker: String): String {
        val decl = src.indexOf(marker)
        assertTrue("missing $marker", decl >= 0)
        val open = src.indexOf('{', decl)
        assertTrue("malformed $marker", open >= 0)
        var depth = 0
        var i = open
        while (i < src.length) {
            when (src[i]) {
                '{' -> depth += 1
                '}' -> {
                    depth -= 1
                    if (depth == 0) return src.substring(open, i + 1)
                }
            }
            i += 1
        }
        throw AssertionError("unbalanced braces in $marker")
    }

    @Test
    fun taskRemovalCannotStopService() {
        // No onTaskRemoved override: the default (keep running) applies, and
        // the manifest must not opt into stopWithTask.
        assertFalse(service().contains("fun onTaskRemoved"))
        val name = "android:name=\".capture.RtmpBroadcastService\""
        val manifestText = manifest()
        val at = manifestText.indexOf(name)
        assertTrue("service missing from manifest", at >= 0)
        val open = manifestText.lastIndexOf("<service", at)
        val close = manifestText.indexOf("/>", at)
        assertTrue("malformed service block", open >= 0 && close > at)
        val block = manifestText.substring(open, close)
        assertFalse(block.contains("stopWithTask"))
        assertTrue(block.contains("foregroundServiceType"))
        assertTrue(block.contains("mediaProjection"))
    }

    @Test
    fun serviceNeverAutoRestarts() {
        assertTrue(functionBody(service(), "override fun onStartCommand").contains("START_NOT_STICKY"))
    }

    @Test
    fun serviceHasNoBindLifetimeCoupling() {
        val decl = "override fun onBind(intent: Intent?): IBinder? = null"
        assertTrue(service().contains(decl))
    }

    @Test
    fun activityStopNeverStopsStream() {
        // Destruction cannot reach the session: no stop signal in
        // onDestroy. The N3 provision cancel is the sole exception —
        // it only aborts the pre-projection worker (which never
        // touched a running session) and drops its key material.
        if (activity().contains("override fun onDestroy")) {
            val onDestroy = functionBody(activity(), "override fun onDestroy")
            assertTrue(onDestroy.contains("provisionCancelled = true"))
            assertFalse(onDestroy.contains("ACTION_STOP"))
            assertFalse(onDestroy.contains("stopBroadcast"))
            assertFalse(onDestroy.contains("stopService"))
            assertFalse(onDestroy.contains("STOP_RTMP"))
            assertFalse(onDestroy.contains("requestStop"))
        }
        val onStop = functionBody(activity(), "override fun onStop()")
        assertTrue(onStop.contains("unregisterReceiver"))
        assertFalse(onStop.contains("ACTION_STOP"))
        assertFalse(onStop.contains("stopBroadcast"))
        assertFalse(onStop.contains("stopService"))
        assertFalse(onStop.contains("STOP_RTMP"))
    }

    @Test
    fun returningActivityReconnectsInsteadOfDuplicating() {
        // onStart restores persisted session state; it never starts a stream.
        val onStart = functionBody(activity(), "override fun onStart()")
        assertTrue(onStart.contains("restoreBroadcastState"))
        assertFalse(onStart.contains("ACTION_START"))
        assertFalse(onStart.contains("startForegroundService"))
        assertFalse(onStart.contains("START_RTMP"))
    }

    @Test
    fun duplicateStartInvalidatesBeforeReleasing() {
        // beginSession (token invalidation) must precede the previous
        // stream's release, whose async onDisconnect is then stale by
        // construction instead of killing the new session.
        val body = functionBody(service(), "private fun startBroadcast(intent: Intent)")
        val invalidate = body.indexOf("beginSession()")
        val release = body.indexOf("previous.release()")
        assertTrue(invalidate >= 0 && release > invalidate)
    }

    @Test
    fun stopReleasesStreamAndProjection() {
        val body = functionBody(service(), "private fun stopBroadcast(")
        assertTrue(body.contains("active?.release()"))
        assertTrue(body.contains("releaseProjection()"))
    }

    @Test
    fun streamRunsAsForegroundService() {
        val dispatch = functionBody(service(), "override fun onStartCommand")
        assertTrue(dispatch.indexOf("promoteForStart(it)") < dispatch.indexOf("startBroadcast(it)"))
        val promote = functionBody(service(), "private fun promoteForStart")
        assertTrue(promote.contains("startForeground("))
        assertFalse(promote.contains("ChatManagerHolder"))
        assertFalse(promote.contains("release("))
    }

    @Test
    fun explicitStopPathExists() {
        assertTrue(service().contains("ACTION_STOP -> stopBroadcast()"))
        assertTrue(service().contains("Stop broadcast"))
    }

    @Test
    fun sceneSeamStaysDefaultOff() {
        assertTrue(service().contains("getBooleanExtra(EXTRA_SCENE_SOURCE, false)"))
        assertTrue(activity().contains("EXTRA_SCENE_SOURCE, false"))
    }

    @Test
    fun sceneText2SeamForwardedBothEnds() {
        // H4 second overlay: null-absent by default, forwarded activity ->
        // service -> SceneSource like the H3 text seam.
        assertTrue(service().contains("getStringExtra(EXTRA_SCENE_TEXT2)"))
        assertTrue(activity().contains("EXTRA_SCENE_TEXT2"))
        assertTrue(sceneSource().contains("subtextContent"))
    }

    @Test
    fun fallbackRetryPreservesSceneExtras() {
        // The one-shot fallback retries with a COPY of the start intent, so
        // scene_text/scene_text2 (and all other extras) survive; only the
        // source selection flips. A rebuilt-from-scratch intent would drop
        // them and silently change the session.
        val body = functionBody(service(), "private fun startBroadcast(intent: Intent)")
        assertTrue(body.contains("startBroadcast(Intent(intent)"))
        assertTrue(body.contains("EXTRA_SCENE_SOURCE, false"))
        assertTrue(body.contains("EXTRA_SCENE_FALLBACK_DONE, true"))
    }

    @Test
    fun sceneConfigDeliveryToService() {
        // H5 editor -> service contract: the GO LIVE intent carries the
        // encoded scene; the service parses it through the pure codec and
        // H4 validation (never around it) into the SceneSource layer list.
        // P0-C: construction lives in the shared buildVideoSource helper
        // (start + recovery attach); the contract pins hold through it.
        assertTrue(activity().contains("EXTRA_SCENE_CONFIG"))
        assertTrue(service().contains("getStringExtra(EXTRA_SCENE_CONFIG)"))
        assertTrue(service().contains("SceneConfigCodec.streamableSpecs"))
        val builder = functionBody(service(), "private fun buildVideoSource(")
        assertTrue(builder.contains("sceneConfig = sceneConfig"))
        assertTrue(builder.contains("SceneConfigCodec.streamableSpecs(sceneConfig).isNotEmpty()"))
        assertTrue(sceneSource().contains("SceneConfigCodec.streamableSpecs(sceneConfig)"))
    }

    @Test
    fun sceneActivationKeepsDefaultWithoutValidScene() {
        // SceneSource activates on the explicit ADB extra (legacy) or a
        // non-empty validated spec list — never on a present-but-invalid
        // config, which falls through to the ScreenSource default.
        // P3: the inline expression moved into the pure policy (same
        // truth plus the pristine-default short-circuit, behaviorally
        // pinned by VideoSourcePolicyTest); the call site feeds it the
        // same inputs.
        val body = functionBody(service(), "private fun startBroadcast(intent: Intent)")
        assertTrue(body.contains("VideoSourcePolicy.shouldUseSceneSource("))
        assertTrue(body.contains("streamableSpecCount = sceneSpecs.size"))
        assertTrue(body.contains("scene invalid, defaulting"))
        assertTrue(body.contains("removeExtra(EXTRA_SCENE_CONFIG)"))
        // P0-C: the default-source build moved into the shared helper;
        // selection still falls through to ScreenSource there.
        val builder = functionBody(service(), "private fun buildVideoSource(")
        assertTrue(builder.contains("ScreenSource(this, projection, sharedCaptureProfile)"))
    }

    @Test
    fun layerSlidersClampStoredValuesToUiRange() {
        // Stored layers may carry codec-valid values outside the narrower
        // UI slider ranges (foreign/corrupt prefs); every write through
        // the activity funnel coerces. Structural pin: the JVM suite
        // cannot render Compose. (R6: the row sliders moved out of the
        // tree with the old panels — the R8 inspector sheet restores
        // their display-side coerce; the funnel clamp pinned here is
        // what protects every write regardless of which UI sends it.)
        val funnel = activity()
        assertTrue(funnel.contains("margin.coerceIn(0, SCENE_LAYER_MAX_MARGIN_UI_PX)"))
        assertTrue(funnel.contains("maxWidth.coerceIn("))
        assertTrue(funnel.contains("alpha.coerceIn(0f, 1f)"))
    }

    @Test
    fun inspectorSlidersCoerceStoredValuesThroughPolicy() {
        // R8: the inspector sheet routes every display value
        // through the tested InspectorPolicy clamps (stored layers
        // may carry codec-valid values outside the UI ranges).
        // Structural pin: the JVM suite cannot render Compose.
        val ui = studioUi()
        assertTrue(ui.contains("InspectorPolicy.displayMargin(layer.marginPx)"))
        assertTrue(ui.contains("InspectorPolicy.displayMaxWidth(layer.maxWidthPx)"))
        assertTrue(ui.contains("InspectorPolicy.displayAlpha(layer.alpha)"))
        assertTrue(ui.contains("InspectorPolicy.displayBorder(layer.borderWidthPx)"))
        assertTrue(ui.contains("InspectorPolicy.displayRadius(layer.cornerRadiusPx)"))
        assertTrue(ui.contains("InspectorPolicy.displayShadow(layer.shadowOffsetPx)"))
    }

    @Test
    fun imageLayersDecodeOnceAtBuildNeverPerFrame() {
        // H6: the provider decodes during overlay build only; the
        // per-frame draw path performs no decode, scale, or load.
        val gl = compositorGl()
        assertTrue(gl.contains("imageProvider?.invoke(uri)"))
        assertTrue(gl.contains("measureImageLocked"))
        val draw = functionBody(gl, "private fun drawOverlaySlotLocked(slot: OverlaySlot)")
        assertTrue(!draw.contains("decode"))
        assertTrue(!draw.contains("imageProvider"))
        assertTrue(!draw.contains("createScaledBitmap"))
        assertTrue(!draw.contains("SceneImageLoader"))
    }

    @Test
    fun sceneSourceWiresNonThrowingImageProvider() {
        val src = sceneSource()
        assertTrue(src.contains("SceneImageLoader.decodeBitmap(appContext.contentResolver, uri)"))
        assertTrue(src.contains("val imageProvider: (String) -> Bitmap?"))
    }

    @Test
    fun imageLoaderNeverThrowsAndDownsamples() {
        val loader = imageLoader()
        assertTrue(loader.contains("catch (_: Throwable)"))
        assertTrue(loader.contains("inSampleSize"))
        assertTrue(loader.contains("MAX_IMAGE_BITMAP_PX"))
    }

    @Test
    fun styledCompositionSharesPaddingRules() {
        // H7: renderer and preview measure styled boxes through the same
        // pure function and draw the same fixed order.
        assertTrue(compositorGl().contains("SceneLayerStyle.styledSize"))
        assertTrue(studioUi().contains("SceneLayerStyle.styledSize"))
        assertTrue(compositorGl().contains("drawStyleUnderlayLocked"))
    }

    @Test
    fun styleWidthsCoercedAtEntry() {
        val act = activity()
        assertTrue(act.contains("width.coerceIn(0, MAX_STYLE_BORDER_PX)"))
        assertTrue(act.contains("radius.coerceIn(0, MAX_STYLE_RADIUS_PX)"))
        assertTrue(act.contains("offset.coerceIn(0, MAX_STYLE_SHADOW_PX)"))
    }

    @Test
    fun liveSwitchRetainsAndDispatchesVideoSource() {
        // H8: the service retains the running video source beside the
        // stream (set together, nulled at all four display-null sites),
        // plans through the pure matrix, and swaps via the library.
        val svc = service()
        assertTrue(svc.contains("activeVideoSource = videoSource"))
        assertEquals(4, svc.split("activeVideoSource = null").size - 1)
        assertTrue(svc.contains("ACTION_UPDATE_SCENE"))
        assertTrue(svc.contains("SceneSwitchPlanner.resolve"))
        val swap = functionBody(svc, "fun swapVideoSource")
        assertTrue(swap.contains("changeVideoSource(replacement)"))
        assertTrue(swap.contains("activeVideoSource = replacement"))
        assertTrue(swap.contains("replacement.release()"))
    }

    @Test
    fun sceneSourceUpdateRebuildsWithRollback() {
        // H8: only live config-started sources update in place, through
        // the GL rebuild; failure best-effort restores the last stack.
        // J4: switches route through the transition entry (CUT default
        // = the historical plain rebuild); rollback stays plain.
        val src = sceneSource()
        assertTrue(src.contains("fun updateScene"))
        assertTrue(src.contains("controller.state != SceneSourceState.STARTED"))
        assertTrue(src.contains("transition: SceneTransition = SceneTransition.DEFAULT"))
        assertTrue(src.contains("gl.transitionToScene(specs, transition)"))
        assertTrue(src.contains("gl.rebuildOverlays(previous)"))
    }

    @Test
    fun rebuildReleasesBeforeBuilding() {
        // H8: rebuild = release + build on the GL thread; the public
        // entry maps build throws to false, never outward.
        val gl = compositorGl()
        val core = functionBody(gl, "fun rebuildOverlaysLocked")
        val release = core.indexOf("releaseOverlaySlotsLocked()")
        val build = core.indexOf("buildSlotsLocked(")
        assertTrue(release >= 0 && build > release)
        val entry = functionBody(gl, "fun rebuildOverlays(")
        assertTrue(entry.contains("rebuildOverlaysLocked(specs)"))
        assertTrue(entry.contains("catch (_: Throwable)"))
    }

    @Test
    fun imageLayersSurviveBuildFilter() {
        // H6 GL init dropped every image layer through a text.isBlank()
        // gate (image specs carry empty text by construction); the H8
        // shared build filters TEXT blankness only.
        val gl = compositorGl()
        assertFalse(gl.contains("spec.text.isBlank()) continue"))
        val build = functionBody(gl, "fun buildSlotsLocked")
        assertTrue(build.contains("it.kind != SceneLayerKind.TEXT || it.text.isNotBlank()"))
    }

    @Test
    fun useWhileStreamingPushesSceneUpdate() {
        // H8: USE persists and, while streaming, pushes the fresh active
        // encoding (or none) to the service update action.
        val body = functionBody(activity(), "onActiveScene")
        assertTrue(body.contains("requestSceneUpdate"))
        assertTrue(body.contains("broadcastActive || broadcastStarting"))
        // K2: delivery bakes placements against the source registry.
        // R4/K6: ... and against the GO LIVE output orientation.
        assertTrue(body.contains("activeSceneEncoding("))
        assertTrue(body.contains("designOrientationForOutputToken(orientation)"))
    }

    @Test
    fun dynamicTickerRefreshesWidgetsInPlace() {
        // H9: one GL-thread ticker re-renders changed widgets into the
        // live textures (erase + re-upload, bitmap reused); release
        // cancels, build re-arms — exactly one ticker per live stack.
        val gl = compositorGl()
        assertTrue(gl.contains("postDelayed(dynamicTickRunnable"))
        assertTrue(gl.contains("removeCallbacks(dynamicTickRunnable)"))
        val refresh = functionBody(gl, "fun refreshTextSlotLocked")
        assertTrue(refresh.contains("slot.lastContent == content"))
        assertTrue(refresh.contains("eraseColor"))
        // J5: same erase + re-upload contract, via a sub-upload (same
        // bitmap, fixed dims — no storage realloc per widget tick).
        assertTrue(refresh.contains("texSubImage2D"))
        assertTrue(refresh.contains("slot.lastContent = content"))
    }

    @Test
    fun widgetTimeContractShared() {
        // H9: renderer and preview format/measure widgets through the
        // same pure contract (same minute, same boxes).
        assertTrue(compositorGl().contains("SceneClockWidgets.formatWallClock"))
        assertTrue(studioUi().contains("SceneClockWidgets.formatWallClock"))
        assertTrue(compositorGl().contains("SceneClockWidgets.WALL_CLOCK_WORST_CASE"))
        assertTrue(studioUi().contains("SceneClockWidgets.WALL_CLOCK_WORST_CASE"))
    }

    @Test
    fun timerEpochThreadsFromSession() {
        // H9: the service session start (monotonic) is the TIMER epoch
        // end to end, so swaps preserve true session uptime.
        assertTrue(service().contains("sessionStartElapsedMs = SystemClock.elapsedRealtime()"))
        assertTrue(sceneSource().contains("timerEpochMs"))
        assertTrue(compositorGl().contains("sessionStartElapsedMs"))
    }

    @Test
    fun widgetAddActionsThreaded() {
        // H9: ADD CLOCK / ADD TIMER reach dedicated add fns.
        // K9: ADD VIEWERS / ADD STATUS join them.
        val act = activity()
        assertTrue(act.contains("fun addClockLayer"))
        assertTrue(act.contains("fun addTimerLayer"))
        assertTrue(act.contains("fun addViewersLayer"))
        assertTrue(act.contains("fun addStatusLayer"))
        val ui = studioUi()
        assertTrue(ui.contains("ADD CLOCK"))
        assertTrue(ui.contains("ADD TIMER"))
        assertTrue(ui.contains("ADD VIEWERS"))
        assertTrue(ui.contains("ADD STATUS"))
    }

    @Test
    fun widgetMetricsBusWiredEndToEnd() {
        // K9: the service publishes live truth + persists the provider
        // half; the activity seeds the bus on create; the GL renderer
        // and the editor preview render both data-widget kinds from
        // the same bus (identical input → identical stream/preview).
        val publish = functionBody(service(), "fun publishState")
        assertTrue(publish.contains("WidgetMetricsBus.markLive(active)"))
        assertTrue(publish.contains("KEY_WIDGET_METRICS"))
        val create = functionBody(activity(), "override fun onCreate")
        assertTrue(create.contains("WidgetMetricsBus.decodeSnapshot"))
        val live = functionBody(compositorGl(), "fun liveWidgetContent")
        assertTrue(live.contains("SceneLayerKind.VIEWERS"))
        assertTrue(live.contains("SceneLayerKind.STATUS"))
        assertTrue(live.contains("WidgetMetricsBus.current"))
        val ui = studioUi()
        assertTrue(ui.contains("SceneLiveWidgets.renderViewers(WidgetMetricsBus.current)"))
        assertTrue(ui.contains("SceneLiveWidgets.renderStatus(WidgetMetricsBus.current)"))
    }

    @Test
    fun studioExchangeWiredEndToEnd() {
        // K10: home offers EXPORT/IMPORT; the activity moves bytes
        // through document pickers, parses into a confirmable preview
        // (rejections surface as scene errors), and merges only on
        // explicit IMPORT confirmation through the persist funnels.
        val ui = studioUi()
        assertTrue(ui.contains("\"EXPORT\""))
        assertTrue(ui.contains("\"IMPORT\""))
        assertTrue(ui.contains("fun ImportPreviewDialog"))
        val act = activity()
        assertTrue(act.contains("CreateDocument"))
        assertTrue(act.contains("SceneExchange.exportPackage"))
        assertTrue(act.contains("SceneExchange.previewImport"))
        assertTrue(act.contains("SceneExchange.commit"))
        val confirm = functionBody(act, "fun confirmImport")
        assertTrue(confirm.contains("persistScenes()"))
        assertTrue(confirm.contains("persistCollections()"))
    }

    @Test
    fun sceneDeliveryAckedOnEveryOutcome() {
        // R9: every updateScene outcome carries the delivery ack, so a
        // pending push always resolves — NOOP acks applied (the bytes
        // ARE what's live), failures ack failed (last-good kept).
        val update = functionBody(service(), "fun updateScene")
        assertTrue(update.contains("SwitchAction.NOOP -> {"))
        assertTrue(update.contains("delivery = DELIVERY_APPLIED"))
        assertTrue(update.contains("delivery = DELIVERY_FAILED"))
        val swap = functionBody(service(), "fun swapVideoSource")
        assertTrue(swap.contains("delivery = DELIVERY_APPLIED"))
        assertTrue(swap.contains("delivery = DELIVERY_FAILED"))
        val publish = functionBody(service(), "fun publishState")
        assertTrue(publish.contains("if (delivery != null) putExtra(EXTRA_STATUS_DELIVERY, delivery)"))
        // The activity resolves exactly one flight per ack, and a stop
        // sinks any flight aimed at the dead session.
        val act = activity()
        assertTrue(act.contains("EXTRA_STATUS_DELIVERY"))
        assertTrue(act.contains("DELIVERY_APPLIED"))
        assertTrue(act.contains("DELIVERY_FAILED"))
        val receive = functionBody(act.substringAfter("private val broadcastStatusReceiver"), "override fun onReceive")
        assertTrue(receive.contains("pushLiveInFlight = false"))
    }

    @Test
    fun sceneDeliveryNeverTouchesSessionContinuity() {
        // R9: a live scene delivery (switch or staged push) swaps or
        // rebuilds VIDEO ONLY — the RTMP session, encoder, capture
        // projection, and audio chain survive every outcome, including
        // failures (which keep the previous source rendering).
        val svc = service()
        val update = functionBody(svc, "fun updateScene")
        // The sole stopSelf is the no-session guard (nothing live to
        // keep); a live delivery never stops anything.
        assertEquals(1, "stopSelf".toRegex().findAll(update).count())
        assertFalse(update.contains("stopBroadcast"))
        assertFalse(update.contains("activeAudioSource"))
        assertFalse(update.contains("activeProjectionCallback"))
        val swap = functionBody(svc, "fun swapVideoSource")
        assertTrue(swap.contains("active.changeVideoSource(replacement)"))
        assertTrue(swap.contains("activeVideoSource = replacement"))
        // Only the UNUSED replacement is released on failure; the
        // retained (previous, still-live) source is never released.
        assertEquals(1, "\\.release\\(\\)".toRegex().findAll(swap).count())
        assertTrue(swap.contains("replacement.release()"))
        assertFalse(swap.contains("stopBroadcast"))
        // IN_PLACE is a compositor rebuild with rollback — no
        // stop/release/teardown of any session resource.
        val inPlace = functionBody(sceneSource(), "fun updateScene")
        assertFalse(inPlace.contains("stop()"))
        assertFalse(inPlace.contains("release()"))
        assertFalse(inPlace.contains("teardown()"))
        assertTrue(inPlace.contains("rebuildOverlays(previous)"))
    }

    @Test
    fun importPathsCannotDamageLiveDelivery() {
        // R10: parsing a file (valid or hostile) never persists,
        // never commits, and never signals the service — the store
        // and the live bytes are untouched until explicit IMPORT.
        val parse = functionBody(activity(), "fun onImportFilePicked")
        assertTrue(parse.contains("SceneExchange.previewImport"))
        assertFalse(parse.contains("persistScenes()"))
        assertFalse(parse.contains("SceneExchange.commit"))
        assertFalse(parse.contains("requestSceneUpdate"))
        assertFalse(parse.contains("liveSceneEncoding"))
        // Confirming merges through the persist funnels only: no
        // delivery-state write, no selection repoint, no push.
        val confirm = functionBody(activity(), "fun confirmImport")
        assertTrue(confirm.contains("SceneExchange.commit"))
        assertTrue(confirm.contains("persistScenes()"))
        assertTrue(confirm.contains("persistCollections()"))
        assertFalse(confirm.contains("liveSceneEncoding"))
        assertFalse(confirm.contains("pushLiveInFlight"))
        assertFalse(confirm.contains("requestSceneUpdate"))
        assertFalse(confirm.contains("activeSceneId ="))
        // Deleting the live scene repoints the selection (never a
        // ghost) without pushing anything (sole-sender pin holds).
        val delete = functionBody(activity(), "fun confirmDeleteScene")
        assertTrue(delete.contains("activeSceneId = remaining.first().id"))
        assertFalse(delete.contains("requestSceneUpdate"))
    }

    @Test
    fun sessionTimerEpochSetOncePerBroadcast() {
        // K9: the TIMER epoch latches exactly once per startBroadcast
        // (a new broadcast) — reconnects, capture reauth, and scene
        // switches must never reset the session clock. The epoch flows
        // into SceneSource constructors as a read-only pass-through.
        val svc = service()
        val latch = "sessionStartElapsedMs = SystemClock.elapsedRealtime()"
        assertEquals(1, latch.toRegex().findAll(svc).count())
        assertTrue(functionBody(svc, "fun startBroadcast").contains(latch))
        assertFalse(
            functionBody(svc, "fun attachCapture").contains("sessionStartElapsedMs =")
        )
    }

    @Test
    fun previewTicksHonestly() {
        // H9: the preview recomposes each second only with a dynamic
        // layer, formatting through the shared contract.
        val preview = functionBody(studioUi(), "fun ScenePreviewCanvas")
        assertTrue(preview.contains("hasDynamicWidgets"))
        assertTrue(preview.contains("LaunchedEffect"))
        assertTrue(preview.contains("delay(1_000L)"))
        assertTrue(preview.contains("SceneClockWidgets.formatElapsed"))
    }

    @Test
    fun failStartReleasesInputEndpoint() {
        // H10: init failure after input setup frees the input ST before
        // EGL (the quitting thread strands anything later); the normal
        // release path shares the same locked step.
        val gl = compositorGl()
        val fail = functionBody(gl, "fun failStart")
        val input = fail.indexOf("releaseInputLocked()")
        val egl = fail.indexOf("releaseEglLocked()")
        assertTrue(input >= 0 && egl > input)
        assertTrue(functionBody(gl, "fun releaseInput(").contains("releaseInputLocked()"))
    }

    @Test
    fun framePathAllocatesNothingHeavy() {
        // H10: per-frame code creates no bitmaps/canvases/paints/rects/
        // buffers and uploads no textures (uploads happen at build and
        // on the 1s widget tick only). The tiny frame metadata + the
        // controller handle are the accepted per-frame allocs.
        val gl = compositorGl()
        for (marker in listOf("fun onFrameAvailable(", "fun drawFrameLocked(", "fun drawOverlaySlotLocked(")) {
            val body = functionBody(gl, marker)
            assertFalse(body.contains("Bitmap."))
            assertFalse(body.contains("Canvas("))
            assertFalse(body.contains("Paint("))
            assertFalse(body.contains("Rect("))
            assertFalse(body.contains("floatBufferOf("))
            assertFalse(body.contains("texImage2D"))
        }
    }

    @Test
    fun previewThumbnailsNeverReloadPerTick() {
        // Content identity, not measured geometry or widget/animation ticks,
        // owns thumbnail loads. Decoding must stay off the Compose UI thread.
        val ui = studioUi()
        assertTrue(ui.contains("val mediaRequests = measured.filter"))
        assertTrue(ui.contains("Triple(it.first.id, it.first.kind, it.first.imageUri)"))
        assertTrue(ui.contains("val imageById by androidx.compose.runtime.produceState"))
        assertTrue(ui.contains("initialValue = emptyMap(), key1 = mediaRequests, key2 = previewResolver"))
        assertTrue(ui.contains("kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO)"))
        assertFalse(ui.contains("val imageById = remember(measured)"))
        val producer = ui.substringAfter("val imageById by").substringBefore("// R4/K6:")
        assertFalse(producer.contains("tickWallMs"))
        assertFalse(producer.contains("tickElapsedMs"))
        assertFalse(producer.contains("tickAnimElapsedMs"))
    }

    @Test
    fun compatFloorStaysAt29() {
        // H10: minSdk 29 is the floor java.time (26+) and
        // ContentResolver.loadThumbnail (29) rely on.
        assertTrue(moduleFile("build.gradle.kts").contains("minSdk = 29"))
    }

    @Test
    fun apiGuardsPresent() {
        // H10: the two SDK-33-gated call sites keep their guards
        // (exported-receiver flag, typed parcelable overload).
        assertEquals(2, service().split("SDK_INT >= 33").size - 1)
        assertTrue(service().contains("RECEIVER_NOT_EXPORTED"))
    }

    @Test
    fun sceneOrientationSelectorThreaded() {
        // Phase I (UI-only; behavior is covered by pure tests): the
        // canvas selector, 9:16 portrait preview, and profile-driven
        // reference dims are wired activity -> shell -> editor.
        val editor = studioUi()
        // R3 renamed the toggle title Canvas -> Orientation (same
        // wiring, now directly above the canvas).
        assertTrue(editor.contains("title = \"Orientation\""))
        assertTrue(editor.contains("9f / 16f"))
        assertTrue(editor.contains("SceneCanvasProfile.referenceCanvas"))
        assertTrue(editor.contains("onSceneOrientation"))
        assertTrue(activity().contains("onSceneOrientation"))
    }

    @Test
    fun serviceLogsSceneOrientation() {
        // Phase I: start path logs the design orientation beside the
        // layer count (sanitized: enum + counts only).
        assertTrue(service().contains("decodedOrientation"))
    }

    @Test
    fun projectionRevocationFlipsGuardWithoutStopping() {
        // Revocation flips the frame guard; teardown authority stays with
        // the service/library stop path — the source never stops anything.
        val src = sceneSource()
        assertTrue(src.contains("registerCallback"))
        assertTrue(src.contains("onProjectionRevoked"))
        assertFalse(src.contains("stopSelf"))
        assertFalse(src.contains("ACTION_STOP"))
        // Scoped to the revocation callback itself (file-level text also
        // matches design comments): guard flip only, no teardown trigger.
        val onStop = functionBody(src, "override fun onStop()")
        assertTrue(onStop.contains("onProjectionRevoked"))
        assertFalse(onStop.contains("requestRelease"))
        assertFalse(onStop.contains("performTeardown"))
        assertFalse(onStop.contains("teardown()"))
    }

    @Test
    fun sceneSwitchNeverTouchesStreamingTransport() {
        // J5 isolation: the live-switch path rebuilds overlays in place
        // or swaps the video source through the library — it never
        // prepares/releases the encoder, RTMP, audio, or projection.
        // (Untestable by instantiation: the service is Android-only.)
        val body = functionBody(service(), "fun updateScene")
        assertTrue(body.contains("SceneSwitchPlanner.resolve"))
        assertTrue(body.contains("swapVideoSource("))
        assertFalse(body.contains("prepareVideo("))
        assertFalse(body.contains("startStream("))
        assertFalse(body.contains("stopStream("))
        assertFalse(body.contains("prepareAudio("))
        assertFalse(body.contains("startAudio("))
        assertFalse(body.contains("stopAudio("))
        assertFalse(body.contains("releaseProjection("))
        assertFalse(body.contains("stopBroadcast("))
        assertFalse(body.contains("startBroadcast("))
        // Source swaps funnel through the retaining helper, never raw.
        assertFalse(body.contains("changeVideoSource("))
    }

    @Test
    fun playerCallbacksAreIdentityGuarded() {
        // J5: callbacks from a retired player (rebuild won the race)
        // must be ignored — an old decoder steers nothing.
        val listener = functionBody(compositorGl(), "fun playerListener")
        assertEquals(2, listener.split("!== player").size - 1)
    }

    @Test
    fun linkedShadersAreDeleted() {
        // J5: shaders detach + delete after a successful link — every
        // scene switch rebuilds programs, so leaked shaders accumulate.
        val body = functionBody(compositorGl(), "fun buildProgramFor")
        assertTrue(body.contains("glDetachShader(programId, vertex)"))
        assertTrue(body.contains("glDetachShader(programId, fragment)"))
        assertTrue(body.contains("glDeleteShader(vertex)"))
        assertTrue(body.contains("glDeleteShader(fragment)"))
    }

    @Test
    fun dynamicRefreshUsesSubUpload() {
        // J5: the widget tick re-uploads the SAME bitmap object (fixed
        // dims) — a sub-upload updates texels without reallocating
        // texture storage every tick.
        val body = functionBody(compositorGl(), "fun refreshTextSlotLocked")
        assertTrue(body.contains("texSubImage2D("))
        assertFalse(body.contains("texImage2D("))
    }

    @Test
    fun slotBitmapsFreedDeterministically() {
        // J5: (a) pre-prepare resume is a no-op (start() in the wrong
        // state would wrongly fail the slot); (b) static slots recycle
        // their CPU bitmap right after upload (only CLOCK/TIMER and
        // K9 VIEWERS/STATUS ever re-read it); video style underlays
        // likewise; (c) a failed
        // image compose returns src to the build recycle set.
        val resume = functionBody(videoPlayer(), "fun resume")
        assertTrue(resume.contains("if (prepared)"))
        val build = functionBody(compositorGl(), "fun buildSlotsLocked")
        assertTrue(build.contains("bitmap.recycle()"))
        assertTrue(build.contains("slot.bitmap = null"))
        val video = functionBody(compositorGl(), "fun buildVideoSlotLocked")
        assertTrue(video.contains("style.recycle()"))
        assertTrue(video.contains("slot.bitmap = null"))
        val compose = functionBody(compositorGl(), "fun composeImageBitmapLocked")
        assertTrue(compose.contains("decodedPending.add(src)"))
    }
}