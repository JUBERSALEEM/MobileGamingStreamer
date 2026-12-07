package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.os.Build
import com.jubersaleem.mobilegamingstreamer.BuildConfig
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes
import kotlinx.coroutines.flow.asStateFlow

/** Local-only, bounded, expiring history; never stores scenes, endpoints or media. */
internal object AdaptiveWorkloadStore {
    private const val PREFS = "asi_local_workload_v1"
    private const val HISTORY = "history"
    data class LearningStatus(val text: String, val observedAtMs: Long? = null, val observing: Boolean = false) {
        fun display(now: Long): String = if (observing &&
            observedAtMs?.let { now >= it && now - it <= 5_000 } != true)
            "No recent learning observation; current progress unknown" else text
    }
    private val mutableStatus = kotlinx.coroutines.flow.MutableStateFlow(LearningStatus("No active learning session"))
    val status = mutableStatus.asStateFlow()
    private val sessionLock = Any()
    private val storageLock = Any()
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "asi-local-learning").apply { isDaemon = true }
    }
    private var session: Long? = null
    private var key: String? = null
    private var collector: AdaptiveWorkloadLearning.Collector? = null
    private var app: Context? = null

    /** Match the actual route's initial projection dimensions; resized/app-only
     * capture cannot be attributed to this identity. */
    fun captureSize(context: Context, profiles: Map<String, DestinationProfile>, reviewed: Boolean): Pair<Int, Int>? = try {
        val first = checkNotNull(profiles.values.firstOrNull())
        val independent = profiles.values.any { !DualOutputPlan.sameRendering(first, it) }
        if (independent) {
            val scene = checkNotNull(if (reviewed) ReferenceScenes.reviewedScene(context, first.sceneId)
                else ReferenceScenes.assigned(context, first.sceneId))
            scene.aspect.width to scene.aspect.height
        } else if (Build.VERSION.SDK_INT >= 30) {
            val bounds = context.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
    } catch (_: Exception) { null }

    fun key(context: Context, profiles: Map<String, DestinationProfile>, settings: StartupSessionSettings,
        reviewed: Boolean): String? = try {
        val outputs = profiles.map { (id, profile) ->
            val scene = if (reviewed) ReferenceScenes.reviewedScene(context, profile.sceneId)
                else ReferenceScenes.assigned(context, profile.sceneId)
            // External media, camera and live widgets can change their work
            // without a scene edit. Their scene identity is not enough to
            // match workload across sessions, so do not learn from them.
            checkNotNull(scene)
            check(scene.background.mode != com.arcstream.studio.ui.model.BackgroundMode.IMAGE)
            check(scene.sources.none { layer -> layer.visible && layer.kind in setOf(
                com.arcstream.studio.ui.model.SceneSourceKind.CAMERA,
                com.arcstream.studio.ui.model.SceneSourceKind.IMAGE,
                com.arcstream.studio.ui.model.SceneSourceKind.VIDEO,
                com.arcstream.studio.ui.model.SceneSourceKind.CHAT,
                com.arcstream.studio.ui.model.SceneSourceKind.ALERT) })
            AdaptiveWorkloadKey.Output(id, profile, scene.toString())
        }
        val capture = checkNotNull(captureSize(context, profiles, reviewed))
        check(capture.first > 0 && capture.second > 0)
        val packageUpdate = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val state = context.getSharedPreferences(RtmpBroadcastService.STATE_PREFS, Context.MODE_PRIVATE)
        val streamMuted = state.getBoolean(RtmpBroadcastService.KEY_STREAM_AUDIO_MUTED, false)
        val micMuted = state.getBoolean(RtmpBroadcastService.KEY_MIC_MUTED, false)
        val audio = checkNotNull(context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager)
        val inputs = audio.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)
            .map { "${it.id}:${it.type}" }.sorted().joinToString(",")
        val preview = NativeScenePreviewRegistry.isAttached()
        val audioSettings = AudioStudioStore.withStableSettings(context) { it }
        AdaptiveWorkloadKey.create(outputs, settings,
            "${Build.FINGERPRINT}|${BuildConfig.VERSION_CODE}|$packageUpdate|$streamMuted|$micMuted|$preview|$inputs|${capture.first}x${capture.second}|$audioSettings")
    } catch (_: Exception) { null }

    fun records(context: Context, now: Long): List<AdaptiveWorkloadLearning.Record> = synchronized(storageLock) {
        AdaptiveWorkloadLearning.decode(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(HISTORY, null), now)
    }

    fun begin(context: Context, sessionId: Long, contextKey: String?, expectedGroups: Set<String>, expectedCapture: Pair<Int, Int>?) = synchronized(sessionLock) {
        collector?.retire()
        app = context.applicationContext
        session = sessionId
        key = contextKey
        collector = if (contextKey == null || expectedGroups.isEmpty() || expectedCapture == null) null
            else AdaptiveWorkloadLearning.Collector(expectedGroups, expectedCapture)
        mutableStatus.value = if (collector == null) LearningStatus("Context unavailable or uses dynamic media; learning is inactive")
            else LearningStatus("Observing this session's local workload; no result yet", observing = true)
    }
    fun retire() = synchronized(sessionLock) {
        collector?.retire(); collector = null; session = null; key = null; app = null
        mutableStatus.value = LearningStatus("Learning stopped or context changed; new session required")
    }
    private data class PendingObservation(val context: Context, val identity: String,
        val observation: AdaptiveWorkloadLearning.Observation, val pressuredGroups: Set<String>,
        val collector: AdaptiveWorkloadLearning.Collector)
    fun observe(sessionId: Long, sample: AdaptiveWorkloadLearning.Sample) {
        val event = synchronized(sessionLock) {
            if (session != sessionId) return
            val activeCollector = collector ?: return
            val observation = activeCollector.observe(sample)
            if (!activeCollector.active) mutableStatus.value = LearningStatus("Workload context changed; learning stopped for this session")
            else if (observation == null) mutableStatus.value = LearningStatus(
                if (activeCollector.progressMs > 0)
                    "Observing local A/V progress: ${activeCollector.progressMs / 1_000} / ${AdaptiveWorkloadLearning.MIN_STARTUP_WINDOW_MS / 1_000} seconds; not a capacity certification"
                else "Observing this session's local workload; waiting for continuous evidence",
                sample.atMs.takeIf { it >= 0 }, observing = true)
            if (observation == null) return
            val context = app ?: return
            val identity = key ?: return
            mutableStatus.value = LearningStatus(when (observation) {
                AdaptiveWorkloadLearning.Observation.PRESSURE ->
                    "Local encoder/render pressure observed; storing limited startup experience"
                AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF ->
                    "Post-intervention relief window observed; storing limited startup experience"
                AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW ->
                    "Ten-minute local progress window observed; storing limited startup experience"
            }, sample.atMs)
            PendingObservation(context, identity, observation, activeCollector.pressuredGroups, activeCollector)
        }
        // Never read or write preferences under the coordinator/render monitor.
        writer.execute {
            synchronized(storageLock) {
                val now = System.currentTimeMillis()
                val preferences = event.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val records = AdaptiveWorkloadLearning.decode(preferences.getString(HISTORY, null), now) +
                    AdaptiveWorkloadLearning.Record(event.identity, event.observation, now,
                        if (event.observation == AdaptiveWorkloadLearning.Observation.PRESSURE ||
                            event.observation == AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF) event.pressuredGroups else emptySet())
                val updated = AdaptiveWorkloadLearning.encode(records, now)
                // Linearize the in-memory preference update with retirement.
                // Preference reads/decoding stay off the ASI monitor; apply() is
                // asynchronous on Android, though its in-memory update is synchronous.
                synchronized(sessionLock) {
                    if (session != sessionId || collector !== event.collector || !event.collector.active || key != event.identity) return@execute
                    preferences.edit().putString(HISTORY, updated).apply()
                }
            }
        }
    }
}
