package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Typeface
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.jubersaleem.mobilegamingstreamer.capture.AudioStudioSettings
import com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore

/** Overlay-only live DSP editor. No Activity, audio source, projection or stream ownership.
 * Capture threads already consume immutable AudioStudioStore snapshots per PCM frame.
 * Native input/voice-focus configuration is deliberately NOT changed here.
 */
internal class FloatingAudioPanel(context: Context, private val textColor: Int, private val mutedColor: Int) : LinearLayout(context) {
    private val studioTypography = OverlayTypography(context)
    private var shown: AudioStudioSettings? = null
    private lateinit var status: TextView
    init { orientation = VERTICAL; AudioStudioStore.load(context); rebuild() }

    fun refresh() {
        if (shown != AudioStudioStore.settings) rebuild() else refreshStatus()
    }
    private fun refreshStatus() {
        status.text = "Mic: ${AudioStudioStore.microphoneState()} · Game: ${AudioStudioStore.gameState()}\nLive changes keep capture and destinations running. No app switch needed."
    }
    private fun save(rebuildControls: Boolean = false, change: (AudioStudioSettings) -> AudioStudioSettings) {
        val before = AudioStudioStore.settings
        // Reset/presets cannot accidentally change a session-owned native route.
        AudioStudioStore.save(context, change(before).copy(voiceFocus = before.voiceFocus))
        shown = AudioStudioStore.settings
        if (rebuildControls) rebuild() else refreshStatus()
    }
    private fun rebuild() {
        removeAllViews()
        shown = AudioStudioStore.settings
        val s = AudioStudioStore.settings
        label("AUDIO · LIVE EFFECTS", true)
        status = label("")
        refreshStatus()
        label("MICROPHONE", true)
        toggle("Voice processing", "microphone", s.microphone) { v -> save { it.copy(microphone = v) } }
        listOf("Natural", "Voice Focus", "Strong Noise Reduction").forEach { name ->
            button("Mic preset: $name", "mic:$name") {
                val p = AudioStudioSettings.microphonePreset(name)
                save(true) { it.copy(microphone = true, noiseReduction = p.noiseReduction,
                    autoGain = p.autoGain, clarity = p.clarity, noiseMix = p.noiseMix) }
            }
        }
        toggle("Noise reduction · native NS may own this session", "noiseReduction", s.noiseReduction) { v -> save { it.copy(noiseReduction = v) } }
        slider("Software noise blend", "noiseMix", s.noiseMix, 0f, 1f) { v -> save { it.copy(noiseMix = v) } }
        toggle("Speech-qualified automatic gain", "autoGain", s.autoGain) { v -> save { it.copy(autoGain = v) } }
        toggle("Voice clarity", "clarity", s.clarity) { v -> save { it.copy(clarity = v) } }
        slider("Mic gain", "micGain", s.micGain, 0f, 2f) { v -> save { it.copy(micGain = v) } }
        label("GAME AUDIO · STREAM COPY", true)
        toggle("Game enhancement", "game", s.game) { v -> save { it.copy(game = v) } }
        listOf("Competitive Gaming", "Immersive Gaming", "Balanced").forEach { name ->
            button("Game preset: $name", "game:$name") {
                val p = AudioStudioSettings.gamePreset(name)
                save(true) { it.copy(game = true, gameBass = p.gameBass, gameClarity = p.gameClarity, gameDynamics = p.gameDynamics) }
            }
        }
        slider("Bass", "gameBass", s.gameBass, -0.25f, 0.25f) { v -> save { it.copy(gameBass = v) } }
        slider("Game clarity", "gameClarity", s.gameClarity, -0.2f, 0.2f) { v -> save { it.copy(gameClarity = v) } }
        toggle("Stereo-linked dynamics", "gameDynamics", s.gameDynamics) { v -> save { it.copy(gameDynamics = v) } }
        slider("Game level", "gameGain", s.gameGain, 0f, 2f) { v -> save { it.copy(gameGain = v) } }
        label("BROADCAST MIX", true)
        slider("Master stream level", "masterGain", s.masterGain, 0f, 1.5f) { v -> save { it.copy(masterGain = v) } }
        toggle("Stereo-linked peak ceiling", "limiter", s.limiter) { v -> save { it.copy(limiter = v) } }
        label("Native voice-focus/input routing changes require a new session; configure those outside a live stream. These effects do not play imported sound clips or change game-speaker DSP.")
        button("Reset live effects (keep native route)", "resetLive") { save(true) { AudioStudioSettings() } }
    }
    private fun label(text: String, heading: Boolean = false): TextView = TextView(context).apply {
        this.text = text; textSize = if (heading) 13f else 11f
        setTextColor(if (heading) textColor else mutedColor)
        typeface = if (heading) studioTypography.bold else studioTypography.regular
        includeFontPadding = false
        setPadding(0, dp(8), 0, dp(6)); addView(this)
    }
    private fun button(text: String, key: String, action: () -> Unit) {
        addView(Button(context).apply { this.text = text; tag = key; textSize = 12f; typeface = studioTypography.bold; isAllCaps = false
            minHeight = dp(48); setOnClickListener { action() } })
    }
    private fun toggle(text: String, key: String, checked: Boolean, change: (Boolean) -> Unit) {
        addView(Switch(context).apply { this.text = text; tag = key; isChecked = checked
            typeface = studioTypography.regular; setTextColor(textColor); textSize = 12f; minHeight = dp(48)
            setOnCheckedChangeListener { _, value -> change(value) } })
    }
    private fun slider(text: String, key: String, value: Float, lo: Float, hi: Float, change: (Float) -> Unit) {
        val caption = label("$text · %.2f".format(value))
        addView(SeekBar(context).apply { tag = key; contentDescription = text; max = 100
            minimumHeight = dp(48); progress = ((value - lo) / (hi - lo) * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, user: Boolean) {
                    if (user) { val next = lo + (hi - lo) * progress / 100
                        caption.text = "$text · %.2f".format(next); change(next) }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            }) })
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
