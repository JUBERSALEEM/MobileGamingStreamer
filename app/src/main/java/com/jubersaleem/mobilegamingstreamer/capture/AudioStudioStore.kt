package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context

/** Volatile immutable snapshots keep preference I/O off capture threads. Same app process only. */
object AudioStudioStore {
    @Volatile var settings = AudioStudioSettings(); private set
    private var initialized = false
    /** Hold across learning identity creation and collector begin, so a live
     * audio edit cannot land between key calculation and session registration. */
    @Synchronized internal fun <T> withStableSettings(context: Context, action: (AudioStudioSettings) -> T): T {
        if (!initialized) load(context)
        return action(settings)
    }
    @Volatile var attached = false
    @Volatile var hasMicrophone = false
    @Volatile var hasGame = false
    fun microphoneState() = when { !attached -> AudioProcessingState.DISABLED; !hasMicrophone -> AudioProcessingState.UNSUPPORTED; !settings.microphone -> AudioProcessingState.BYPASSED; else -> AudioProcessingState.ACTIVE }
    fun gameState() = when { !attached -> AudioProcessingState.DISABLED; !hasGame -> AudioProcessingState.UNSUPPORTED; !settings.game -> AudioProcessingState.BYPASSED; else -> AudioProcessingState.ACTIVE }
    @Volatile var nativeAec = false
    @Volatile var nativeNs = false
    @Volatile var masterPeak = 0f
    @Volatile var clipCount = 0L
    @Volatile var microphonePeak = 0f
    @Volatile var detail = "Disabled · no processed capture session"
    @Synchronized fun load(context: Context) {
        val p = context.getSharedPreferences("audio_studio_v1", Context.MODE_PRIVATE)
        val next = AudioStudioSettings(p.getBoolean("mic",true),p.getBoolean("ns",true),p.getBoolean("agc",true),p.getBoolean("clarity",true),p.getFloat("micGain",1f),p.getBoolean("game",false),p.getFloat("bass",0f),p.getFloat("gameClarity",0f),p.getBoolean("dynamics",false),p.getFloat("gameGain",1f),p.getFloat("master",1f),p.getBoolean("limiter",true),p.getFloat("noiseMix",1f),p.getBoolean("voiceFocus",true)).validated()
        if (initialized && settings != next) AdaptiveWorkloadStore.retire()
        settings = next
        initialized = true
    }
    @Synchronized fun save(context: Context, value: AudioStudioSettings) {
        val s = value.validated()
        if (!initialized) load(context)
        if (settings != s) AdaptiveWorkloadStore.retire()
        settings = s
        context.getSharedPreferences("audio_studio_v1",Context.MODE_PRIVATE).edit()
            .putBoolean("voiceFocus",s.voiceFocus).putBoolean("mic",s.microphone).putBoolean("ns",s.noiseReduction).putBoolean("agc",s.autoGain)
            .putBoolean("clarity",s.clarity).putFloat("micGain",s.micGain).putBoolean("game",s.game)
            .putFloat("bass",s.gameBass).putFloat("gameClarity",s.gameClarity).putBoolean("dynamics",s.gameDynamics)
            .putFloat("gameGain",s.gameGain).putFloat("master",s.masterGain).putBoolean("limiter",s.limiter).putFloat("noiseMix",s.noiseMix).apply()
    }
}
