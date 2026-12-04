package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.CompactUiMetrics
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.*
import com.jubersaleem.mobilegamingstreamer.capture.*

/** Source-owned DSP controls. Does not request capture, change routes, or start a broadcast. */
class AudioStudioActivity : Activity() {
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private val handler=Handler(Looper.getMainLooper())
    private val tick=object:Runnable { override fun run(){
        status.text="${if(AudioStudioStore.attached) "Active · processed capture attached" else "Disabled · processed capture not attached"}\n${AudioStudioStore.detail}\nAEC: ${AudioStudioStore.nativeAec} · Native NS: ${AudioStudioStore.nativeNs}\nMic: ${AudioStudioStore.microphoneState()} · Game: ${AudioStudioStore.gameState()}\nMic peak: ${(AudioStudioStore.microphonePeak*100).toInt()}% · Mix peak: ${(AudioStudioStore.masterPeak*100).toInt()}% · Pre-limiter overload frames: ${AudioStudioStore.clipCount}"
        handler.postDelayed(this,500)
    }}
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); AudioStudioStore.load(this); build() }
    override fun onResume(){super.onResume();handler.post(tick)}
    override fun onPause(){handler.removeCallbacks(tick);super.onPause()}
    private fun save(change:(AudioStudioSettings)->AudioStudioSettings){AudioStudioStore.save(this,change(AudioStudioStore.settings))}
    private fun build(){
        body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(16),dp(16),dp(20));setBackgroundColor(0xff0b1020.toInt())}
        setContentView(ScrollView(this).apply{addView(body)})
        title("Mobile Gaming Streamer  /  Audio Studio",22f)
        status=title("Capture not attached",13f)
        title("MICROPHONE",18f)
        toggle("Voice processing (off = software bypass)",AudioStudioStore.settings.microphone){v->save{it.copy(microphone=v)}}
        presets(listOf("Natural","Voice Focus","Strong Noise Reduction")){name->val p=AudioStudioSettings.microphonePreset(name);save{it.copy(microphone=true,noiseReduction=p.noiseReduction,autoGain=p.autoGain,clarity=p.clarity,noiseMix=p.noiseMix)};build()}
        toggle("Voice focus · echo/room suppression (restart stream); may reduce speaker teammate voices",AudioStudioStore.settings.voiceFocus){v->save{it.copy(voiceFocus=v)}}
        toggle("Gentle noise reduction · skipped when native NS owns session",AudioStudioStore.settings.noiseReduction){v->save{it.copy(noiseReduction=v)}}
        slider("Software noise reduction blend (native NS has no level API)",AudioStudioStore.settings.noiseMix,0f,1f){v->save{it.copy(noiseMix=v)}}
        toggle("Speech-qualified automatic gain · bounded +6 dB",AudioStudioStore.settings.autoGain){v->save{it.copy(autoGain=v)}}
        toggle("Voice clarity / presence",AudioStudioStore.settings.clarity){v->save{it.copy(clarity=v)}}
        slider("Mic gain",AudioStudioStore.settings.micGain,0f,2f){v->save{it.copy(micGain=v)}}
        title("High-pass + gentle compression are active with voice processing. AEC is route/session dependent. Bypass does not bypass device firmware or active native AEC/NS.",12f)
        title("GAME AUDIO · STREAM COPY",18f)
        toggle("Game enhancement",AudioStudioStore.settings.game){v->save{it.copy(game=v)}}
        presets(listOf("Competitive Gaming","Immersive Gaming","Balanced")){name->val p=AudioStudioSettings.gamePreset(name);save{it.copy(game=true,gameBass=p.gameBass,gameClarity=p.gameClarity,gameDynamics=p.gameDynamics)};build()}
        slider("Bass balance",AudioStudioStore.settings.gameBass,-0.25f,0.25f){v->save{it.copy(gameBass=v)}}
        slider("Clarity",AudioStudioStore.settings.gameClarity,-0.2f,0.2f){v->save{it.copy(gameClarity=v)}}
        toggle("Gentle stereo-linked dynamics",AudioStudioStore.settings.gameDynamics){v->save{it.copy(gameDynamics=v)}}
        title("Stereo preserved · no widening or voice suppression. Applies to the captured stream copy in game-only and split capture modes.",12f)
        title("BROADCAST MIX",18f)
        slider("Game level",AudioStudioStore.settings.gameGain,0f,2f){v->save{it.copy(gameGain=v)}}
        slider("Master stream level",AudioStudioStore.settings.masterGain,0f,1.5f){v->save{it.copy(masterGain=v)}}
        toggle("Stereo-linked peak ceiling",AudioStudioStore.settings.limiter){v->save{it.copy(limiter=v)}}
        title("Independent mic and stream mutes remain in floating Setup. Gain zero silences its source. Master affects stream only.",12f)
        title("LOCAL PLAYBACK · UNSUPPORTED HERE",18f)
        title("This capture engine does not replay captured game audio. There is no local monitoring AudioTrack to enhance. Another app's game speakers and Samsung Dolby/Adapt Sound are not controlled. Local speaker mute remains the existing device music-volume control, not DSP. No feedback monitor has been added.",13f)
        button("RESET AUDIO DEFAULTS"){AudioStudioStore.save(this,AudioStudioSettings());build()}
        button("BACK TO GAME"){finish()}
    }
    private fun title(text:String,size:Float):TextView=TextView(this).apply{this.text=text;textSize=CompactUiMetrics.text(size);setTextColor(0xffecf1ff.toInt());setPadding(dp(2),dp(10),dp(2),dp(6));if(size>=18)typeface=Typeface.DEFAULT_BOLD;body.addView(this)}
    private fun toggle(label:String,value:Boolean,change:(Boolean)->Unit){body.addView(Switch(this).apply{text=label;setTextColor(Color.WHITE);isChecked=value;minHeight=dp(48);textSize=13f;setOnCheckedChangeListener{_,v->change(v)}})}
    private fun slider(label:String,value:Float,lo:Float,hi:Float,change:(Float)->Unit){val caption=title("$label · %.2f".format(value),14f);body.addView(SeekBar(this).apply{minimumHeight=dp(48);max=100;progress=((value-lo)/(hi-lo)*100).toInt();setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar?,p:Int,user:Boolean){if(user){val v=lo+(hi-lo)*p/100;caption.text="$label · %.2f".format(v);change(v)}};override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){} })})}
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
    private fun presets(names:List<String>,action:(String)->Unit){names.forEach{name->button(name){action(name)}}}
    private fun button(label:String,action:()->Unit){body.addView(Button(this).apply{text=label;textSize=13f;minimumHeight=dp(48);setPadding(dp(12),dp(6),dp(12),dp(6));setTextColor(Color.WHITE);background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(0xff173866.toInt(),0xff233353.toInt())).apply{cornerRadius=dp(14).toFloat()};setOnClickListener{action()}} ,LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT).apply{topMargin=dp(6)})}
}
