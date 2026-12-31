package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioPlaybackCaptureConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.util.Log
import com.pedro.encoder.Frame
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.audio.MicrophoneManager
import com.pedro.encoder.input.sources.audio.AudioSource
import java.util.concurrent.ArrayBlockingQueue

/** Lifecycle state of the game-playback capture leg, reported only by explicit dumpsys probe. */
enum class PlaybackCaptureState { NOT_PREPARED, PREPARED, RUNNING, CREATE_FAILED, START_FAILED, STOPPED }

/** Independent AudioRecord inputs. Only the microphone session receives AEC/NS. */
class ProcessedMixAudioSource(
 private val projection: MediaProjection,
 private val includeGamePlayback: Boolean,
 private val microphoneAudioSource: Int = MediaRecorder.AudioSource.MIC,
 private val audioModeProvider: (() -> String)? = null
) : AudioSource() {
 private val micFrames=ArrayBlockingQueue<Frame>(8);private val gameFrames=ArrayBlockingQueue<Frame>(8)
 private val captureProgress = AudioCaptureProgress(includeGamePlayback)
 internal fun sampleCaptureProgress(now: Long): AudioCaptureProgress.State =
  captureProgress.sample(now, sampleRate, if (isStereo) 2 else 1, running)
 @Volatile private var voiceChain:VoiceOptimizer?=null
 private var gameProcessor:StereoGameProcessor?=null
 private var masterProcessor:StreamMasterProcessor?=null
 private fun finishMix(data:ByteArray):ByteArray {
  val result=masterProcessor?.processOwned(data,AudioStudioStore.settings)?:data
  AudioStudioStore.masterPeak=masterProcessor?.peak?:0f
  AudioStudioStore.clipCount=masterProcessor?.clippedSamples?:0L
  return result
 }

 /**
  * The leg that failed in the most recent create(), or null when it succeeded
  * or has not run. Reset on every create() so a stale failure never leaks.
  */
 @Volatile var failedLeg: AudioLeg? = null
  private set
 /** Explicit ADB-dumps-only diagnostics; never broadcast to the UI or sent off-device. */
 @Volatile var playbackCaptureState: PlaybackCaptureState = PlaybackCaptureState.NOT_PREPARED
  private set
 @Volatile var createErrorClass: String? = null
  private set
 @Volatile var startErrorClass: String? = null
  private set
 /** Real PCM bytes delivered by the playback capture callback, not an inferred gain level. */
 @Volatile var gamePcmBytes: Long = 0L
  private set
 @Volatile var audioModeLabel: String = "UNKNOWN"
  private set
 private var micManager:SafeMicrophoneManager?=null
 @Volatile private var preferredInput:AudioDeviceInfo?=null
 @Volatile private var output:GetMicrophoneData?=null
 @Volatile private var running=false
 @Volatile private var muted=false
 @Volatile private var micMuted=false
 @Volatile private var micGain=1f
 @Volatile private var gameGain=1f
 @Volatile private var mixerThread:Thread?=null
 @Volatile private var aec:AcousticEchoCanceler?=null
 @Volatile private var ns:NoiseSuppressor?=null
 private val micCallback=object:GetMicrophoneData{
  override fun inputPCMData(frame:Frame){
   if(!running || !validFrame(frame))return
   captureProgress.microphone(frame.size)
   val processor=voiceChain?:return
   // T16: when the mic is muted and not mixed with game playback, the processed mic is
   // discarded and replaced with silence. Skip the voice-chain DSP (noise gate, AGC,
   // compressor, presence EQ) and the peak scan entirely — the output is zeros regardless.
   // Audio quality is preserved (muted = silence), unmute latency is preserved (processing
   // resumes the moment mute clears), and sample clocks are preserved (the frame still
   // flows with its original timestamp). The includeGamePlayback path is unchanged.
   if(muted && !includeGamePlayback){
    val silence=ByteArray(frame.size)
    output?.inputPCMData(Frame(silence,0,silence.size,frame.timeStamp))
    return
   }
   if(micMuted){
    AudioStudioStore.microphonePeak=0f
    if(includeGamePlayback)return
    val silence=ByteArray(frame.size)
    output?.inputPCMData(Frame(silence,0,silence.size,frame.timeStamp))
    return
   }
   val nativeNoiseWanted=AudioStudioStore.settings.microphone && AudioStudioStore.settings.noiseReduction
   ns?.let { effect -> runCatching { if(effect.enabled!=nativeNoiseWanted) effect.enabled=nativeNoiseWanted } }
   AudioStudioStore.nativeNs=nsAttached
   AudioStudioStore.nativeAec=aecAttached
   val data=processor.process(frame.buffer,frame.offset,frame.size,AudioStudioStore.settings,nsAttached)
   var peak=0
   var index=frame.offset
   while(index+1<frame.offset+frame.size){val n=((frame.buffer[index].toInt() and 255) or (frame.buffer[index+1].toInt() shl 8)).toShort().toInt();peak=maxOf(peak,kotlin.math.abs(n));index+=2}
   AudioStudioStore.microphonePeak=peak/32768f
   if(!running)return
   val clean=Frame(data,0,data.size,frame.timeStamp)
   if(includeGamePlayback)offerLatest(micFrames,clean)
   else{
    val outBuf=if(muted){data.fill(0);data}else{Pcm16AudioMixer.scaleInPlace(data,effectiveMicGain());finishMix(data)}
    output?.inputPCMData(Frame(outBuf,0,outBuf.size,clean.timeStamp))
   }
  }
 }
 private val gameCallback=object:GetMicrophoneData{
  override fun inputPCMData(frame:Frame){
   if(!running || !validFrame(frame))return
   captureProgress.game(frame.size)
   gamePcmBytes+=frame.size
   val raw=frame.buffer.copyOfRange(frame.offset,frame.offset+frame.size)
   val data=gameProcessor?.processOwned(raw,AudioStudioStore.settings)?:raw
   offerLatest(gameFrames,Frame(data,0,data.size,frame.timeStamp))
  }
 }
 private var gameManager=SafeMicrophoneManager(gameCallback)
 override fun create(sampleRate:Int,isStereo:Boolean,echoCanceler:Boolean,noiseSuppressor:Boolean):Boolean{
  if(running){Log.w(TAG,"Refusing to reinitialize a running audio source");return false}
  // RootEncoder init() can call create twice: free prior prepared recorders as well as effects.
  releaseResources()
  playbackCaptureState=PlaybackCaptureState.NOT_PREPARED
  captureProgress.reset()
  micFrames.clear();gameFrames.clear()
  gamePcmBytes=0L
  createErrorClass=null
  startErrorClass=null
  audioModeLabel=audioModeProvider?.invoke() ?: (if(includeGamePlayback)"PLAYBACK_MIX" else "MIC_ONLY")
  // A fresh manager also resets RootEncoder's private "created" flag after prepare-only release.
  gameManager=SafeMicrophoneManager(gameCallback)
  failedLeg=null
  gameProcessor=StereoGameProcessor(sampleRate,if(isStereo)2 else 1)
  masterProcessor=StreamMasterProcessor(if(isStereo)2 else 1)
  val accessibilityService = MgsMicAccessibilityService.instance
  micManager = accessibilityService?.createMicrophoneManager(micCallback) ?: SafeMicrophoneManager(micCallback)
  val mic = micManager ?: run { failedLeg=AudioLeg.MICROPHONE; return false }
  preferredInput?.let { mic.setPreferredDevice(it) }
  if(!mic.createMicrophone(microphoneAudioSource,sampleRate,isStereo,false,false)){
   Log.e(TAG,"Mic AudioRecord init failed source="+microphoneAudioSource+" accessibility="+(accessibilityService != null))
   failedLeg=AudioLeg.MICROPHONE
   playbackCaptureState=PlaybackCaptureState.CREATE_FAILED
   releaseResources()
   return false
  }
  val sessionId=mic.microphoneSessionId()
  // On the built-in speaker route, the microphone must retain teammate voice played
  // acoustically by the phone. AEC/NS can classify that speaker output as echo/noise
  // and remove it, so keep platform cancellation off and use gentler software
  // reduction for the Glip-compatible route.
  val voiceFocus = AudioStudioStore.settings.voiceFocus
  val preserveSpeakerPlayback = accessibilityService != null && preferredInput == null && !voiceFocus
  voiceChain=VoiceOptimizer(sampleRate,if(isStereo)2 else 1,if(voiceFocus)120f else MIC_HIGHPASS_HZ,
   preserveSpeakerPlayback=preserveSpeakerPlayback, voiceFocus=voiceFocus)
  if(sessionId!=null && !preserveSpeakerPlayback){
   if(echoCanceler || voiceFocus){
    if(!runCatching{AcousticEchoCanceler.isAvailable()}.getOrDefault(false))Log.w(TAG,"Platform AEC requested but not available on this device")
    else{aec=enableMicrophoneEffect{AcousticEchoCanceler.create(sessionId)}
     if(aec==null)Log.w(TAG,"Platform AEC attach failed for microphone session "+sessionId)}
   }
   if(noiseSuppressor || (voiceFocus && AudioStudioStore.settings.noiseReduction)){
    if(!runCatching{NoiseSuppressor.isAvailable()}.getOrDefault(false))Log.w(TAG,"Platform NS requested but not available on this device")
    else{ns=enableMicrophoneEffect{NoiseSuppressor.create(sessionId)}
     if(ns==null)Log.w(TAG,"Platform NS attach failed for microphone session "+sessionId)}
   }
  }else if(sessionId!=null){
   Log.i(TAG,"Platform AEC/NS skipped on BGMI speaker route to preserve acoustic teammate voice")
  }
  if(includeGamePlayback){
   val cfg=AudioPlaybackCaptureConfiguration.Builder(projection).addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
   val gameCreated=try{
    gameManager.createInternalMicrophone(cfg,sampleRate,isStereo,false,false)
   }catch(error:Throwable){
    createErrorClass=error.javaClass.simpleName
    Log.e(TAG,"Playback AudioRecord init threw "+createErrorClass)
    false
   }
   if(!gameCreated){
    Log.e(TAG,"Playback AudioRecord init failed")
    failedLeg=AudioLeg.GAME_AUDIO
    playbackCaptureState=PlaybackCaptureState.CREATE_FAILED
    releaseResources()
    return false
   }
  }
  playbackCaptureState=PlaybackCaptureState.PREPARED
  AudioStudioStore.attached=false
  AudioStudioStore.nativeAec=aecAttached;AudioStudioStore.nativeNs=nsAttached
  AudioStudioStore.detail="Processed split capture prepared · " + sampleRate + " Hz · " + (if(isStereo)"stereo" else "mono")
  Log.i(TAG,"Split inputs ready rate="+sampleRate+" game="+includeGamePlayback+" micSource="+microphoneAudioSource+" accessibility="+(accessibilityService != null)+" preserveSpeaker="+preserveSpeakerPlayback+" AEC="+aecAttached+" NS="+nsAttached+" voiceChain=adaptive-reduction+gate+speech-agc+compressor+presence highpass="+(if(voiceFocus)120f else MIC_HIGHPASS_HZ)+"Hz playbackDSP=off")
  return true
 }
 /** Live effect state reported to the UI while broadcasting. */
 val aecAttached:Boolean get()=runCatching{aec?.enabled==true}.getOrDefault(false)
 val nsAttached:Boolean get()=runCatching{ns?.enabled==true}.getOrDefault(false)
 val voiceOptimizerActive:Boolean get()=voiceChain!=null
 fun setPreferredDevice(device:AudioDeviceInfo?):Boolean {
  preferredInput=device
  return micManager?.setPreferredDevice(device) ?: true
 }
 /**
  * N6 independent mic mute: zeroes the microphone leg only (the
  * game leg keeps its gain). Genuine because the two legs mix from
  * independent recorders — muting one cannot touch the other.
  */
 fun setMicMuted(muted: Boolean) { micMuted = muted }
 val isMicMuted: Boolean get() = micMuted
 private fun effectiveMicGain(): Float = if (micMuted) 0f else micGain * AudioStudioStore.settings.micGain
 fun setMicrophoneGain(value:Float){micGain=if(value.isFinite())value.coerceIn(0f,2f)else 1f}
 fun setPlaybackGain(value:Float){gameGain=if(value.isFinite())value.coerceIn(0f,2f)else 1f}
 fun mute(){muted=true}
 fun unMute(){muted=false}
 override fun start(getMicrophoneData:GetMicrophoneData){
  output=getMicrophoneData;if(running)return;if(!created)throw IllegalStateException("Audio source not prepared");running=true
  AudioStudioStore.attached=true
  AudioStudioStore.hasMicrophone=true;AudioStudioStore.hasGame=includeGamePlayback
  try{if(includeGamePlayback){
   val worker=Thread({mixLoop()},"MGS-AudioMixer").apply{priority=Thread.NORM_PRIORITY}
   mixerThread=worker;worker.start();gameManager.start()
  };micManager?.start();playbackCaptureState=PlaybackCaptureState.RUNNING}
  catch(e:Exception){startErrorClass=e.javaClass.simpleName;playbackCaptureState=PlaybackCaptureState.START_FAILED;stop();throw IllegalStateException("Could not start split audio capture",e)}
 }
 /** Fixed-duration mixer: consume samples, not one arbitrarily sized packet
  * from each recorder. Short packets retain their tails for the next tick.
  * A stalled leg contributes silence while the other leg continues. */
 private fun mixLoop(){
  val channels=if(isStereo)2 else 1
  val tickFrames=sampleRate/100 // exactly 10ms at both supported sample rates
  val tickNs=10_000_000L
  val micPcm=Pcm16FrameReservoir(channels,sampleRate/10)
  val gamePcm=Pcm16FrameReservoir(channels,sampleRate/10)
  // Scratch never crosses the asynchronous encoder boundary. Every mixed
  // output remains a new buffer because RootEncoder queues Frame references.
  val micScratch=ByteArray(tickFrames*channels*2)
  val gameScratch=ByteArray(tickFrames*channels*2)
  val clock=PcmSampleClock(sampleRate,com.pedro.common.TimeUtils.getCurrentTimeMicro())
  var deadline=System.nanoTime()+30_000_000L // bounded startup jitter buffer
  Log.i(TAG,"Mixer fixed PCM cadence: rate=$sampleRate channels=$channels frames=$tickFrames tick=10ms buffer=30ms")
  while(running&&Thread.currentThread()===mixerThread&&!Thread.currentThread().isInterrupted)try{
   val remaining=deadline-System.nanoTime()
   if(remaining>0){Thread.sleep(remaining/1_000_000L,(remaining%1_000_000L).toInt());continue}
   if(!running)break
   // Do not burst stale packets after a suspended/blocked worker. Advance the
   // media timeline by the skipped sample duration and recover at real time.
   val lateTicks=(System.nanoTime()-deadline)/tickNs
   if(lateTicks>10){
    clock.skip(lateTicks*tickFrames)
    deadline+=lateTicks*tickNs
    micPcm.clear();gamePcm.clear();micFrames.clear();gameFrames.clear()
    Log.w(TAG,"Mixer skipped $lateTicks late ticks; stale PCM discarded")
   }
   while(true){val packet=micFrames.poll()?:break;micPcm.append(packet.buffer)}
   while(true){val packet=gameFrames.poll()?:break;gamePcm.append(packet.buffer)}
   micPcm.takeInto(tickFrames,micScratch)
   gamePcm.takeInto(tickFrames,gameScratch)
   val data=if(muted)ByteArray(micScratch.size)else finishMix(Pcm16AudioMixer.mix(
    micScratch,gameScratch,effectiveMicGain(),gameGain * AudioStudioStore.settings.gameGain))
   val timestamp=clock.next(tickFrames)
   Probe.record(Probe.Stage.AUDIO_PCM_OUTPUT, ptsNs = timestamp * 1000)
   if(running&&Thread.currentThread()===mixerThread)output?.inputPCMData(Frame(data,0,data.size,timestamp))
   deadline+=tickNs
  }catch(_:InterruptedException){Thread.currentThread().interrupt();break}catch(e:Exception){
   Log.e(TAG,"Mixer failure: "+e.javaClass.simpleName)
   deadline=System.nanoTime()+tickNs
  }
 }
 private fun validFrame(frame:Frame):Boolean=frame.offset>=0 && frame.size>0 && frame.size%(if(isStereo)4 else 2)==0 &&
  frame.offset<=frame.buffer.size && frame.size<=frame.buffer.size-frame.offset
 private fun offerLatest(q:ArrayBlockingQueue<Frame>,f:Frame){if(!q.offer(f)){q.poll();q.offer(f)}}
 override fun stop(){running=false;output=null;mixerThread?.interrupt();releaseResources();if(playbackCaptureState!=PlaybackCaptureState.START_FAILED)playbackCaptureState=PlaybackCaptureState.STOPPED;try{mixerThread?.join(300)}catch(_:InterruptedException){Thread.currentThread().interrupt()};mixerThread=null;micFrames.clear();gameFrames.clear();output=null}
 /** A created effect is not necessarily enabled: check the platform status and release on failure. */
 private fun <T:AudioEffect> enableMicrophoneEffect(factory:()->T?):T?{
  val effect=runCatching{factory()}.getOrNull()?:return null
  if(runCatching{effect.setEnabled(true)==AudioEffect.SUCCESS && effect.enabled}.getOrDefault(false))return effect
  runCatching{effect.release()}
  return null
 }
 private fun releaseAudioEffects(){
  runCatching{aec?.enabled=false};runCatching{ns?.enabled=false};runCatching{aec?.release()};runCatching{ns?.release()};aec=null;ns=null
 }
 private fun releaseResources(){
  releaseAudioEffects();voiceChain=null
  gameProcessor=null;masterProcessor=null
  AudioStudioStore.attached=false;AudioStudioStore.nativeAec=false;AudioStudioStore.nativeNs=false
  AudioStudioStore.masterPeak=0f;AudioStudioStore.microphonePeak=0f
  AudioStudioStore.detail="Disabled · no processed capture session"
  micManager?.safeStop();micManager=null
  if(includeGamePlayback)gameManager.safeStop()
 }
 override fun isRunning():Boolean=running&&(micManager?.isRunning==true)&&(!includeGamePlayback||gameManager.isRunning)
 override fun release()=stop()
 companion object{private const val TAG="MGS-SplitAudio";const val MIC_HIGHPASS_HZ=80f}
}

/** RootEncoder's stop() assumes recording has started; prepare failures need a safe release path. */
internal class SafeMicrophoneManager(callback:GetMicrophoneData):MicrophoneManager(callback){
 fun microphoneSessionId():Int?=audioRecord?.audioSessionId
 fun safeStop(){if(isRunning)runCatching{super.stop()}else{
  runCatching{audioRecord?.release()};audioRecord=null
  runCatching{audioRecordDevice?.release()};audioRecordDevice=null
 }}
}
