package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.encoder.input.audio.CustomAudioEffect

/** Inserted in RootEncoder's existing game-only source; never opens a microphone or playback output. */
class GameStreamAudioEffect(private val rate:()->Int, private val stereo:()->Boolean):CustomAudioEffect() {
    private var processor:StereoGameProcessor?=null
    private var master:StreamMasterProcessor?=null
    private var format=0
    // Built once per format change instead of per frame; the value is identical
    // for the lifetime of a configuration.
    private var cachedDetail="Game-only stream DSP"
    override fun process(pcmBuffer:ByteArray):ByteArray {
        val sampleRate=rate();if(sampleRate !in 8000..192000)return pcmBuffer
        val channels=if(stereo())2 else 1
        val key=sampleRate*10+channels
        if(format!=key){processor=StereoGameProcessor(sampleRate,channels);master=StreamMasterProcessor(channels)
            cachedDetail="Game-only stream DSP · $sampleRate Hz · $channels channels · microphone unavailable";format=key}
        val s=AudioStudioStore.settings
        // The capture array belongs to RootEncoder and may be reused on the
        // next read, so it must never be mutated in place. One fresh output
        // buffer per frame (the returned buffer is owned by the encoder queue);
        // all DSP passes mutate it in place, so this path allocates one full
        // frame instead of a copy plus a mixer output.
        val work=ByteArray(pcmBuffer.size)
        System.arraycopy(pcmBuffer,0,work,0,pcmBuffer.size)
        if(s.game)processor!!.processOwned(work,s)
        Pcm16AudioMixer.scaleInPlace(work,s.gameGain)
        val result=master!!.processOwned(work,s)
        AudioStudioStore.attached=true
        AudioStudioStore.hasMicrophone=false;AudioStudioStore.hasGame=true
        AudioStudioStore.nativeAec=false;AudioStudioStore.nativeNs=false
        AudioStudioStore.detail=cachedDetail
        AudioStudioStore.masterPeak=master!!.peak;AudioStudioStore.clipCount=master!!.clippedSamples
        return result
    }
}
