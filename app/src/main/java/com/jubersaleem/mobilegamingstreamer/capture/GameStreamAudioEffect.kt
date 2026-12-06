package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.encoder.input.audio.CustomAudioEffect

/** Inserted in RootEncoder's existing game-only source; never opens a microphone or playback output. */
class GameStreamAudioEffect(private val rate:()->Int, private val stereo:()->Boolean):CustomAudioEffect() {
    private var processor:StereoGameProcessor?=null
    private var master:StreamMasterProcessor?=null
    private var format=0
    override fun process(pcmBuffer:ByteArray):ByteArray {
        val sampleRate=rate();if(sampleRate !in 8000..192000)return pcmBuffer
        val channels=if(stereo())2 else 1
        val key=sampleRate*10+channels
        if(format!=key){processor=StereoGameProcessor(sampleRate,channels);master=StreamMasterProcessor(channels);format=key}
        val s=AudioStudioStore.settings
        // The capture array belongs to RootEncoder and may be reused on the
        // next read. When game DSP is bypassed it is safe to read directly:
        // mix() creates a distinct output before the callback returns.
        val game=if(s.game)processor!!.process(pcmBuffer,s) else pcmBuffer
        val gained=Pcm16AudioMixer.mix(ByteArray(0),game,0f,s.gameGain)
        val result=master!!.processOwned(gained,s)
        AudioStudioStore.attached=true
        AudioStudioStore.hasMicrophone=false;AudioStudioStore.hasGame=true
        AudioStudioStore.nativeAec=false;AudioStudioStore.nativeNs=false
        AudioStudioStore.detail="Game-only stream DSP · $sampleRate Hz · $channels channels · microphone unavailable"
        AudioStudioStore.masterPeak=master!!.peak;AudioStudioStore.clipCount=master!!.clippedSamples
        return result
    }
}
