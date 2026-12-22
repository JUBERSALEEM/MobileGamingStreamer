/*
 * Copyright (C) 2024 pedroSG94.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.pedro.rtmp.rtmp

import android.util.Log
import com.pedro.common.AudioCodec
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.common.base.BaseSender
import com.pedro.common.frame.MediaFrame
import com.pedro.common.onMainThread
import com.pedro.rtmp.flv.BasePacket
import com.pedro.rtmp.flv.FlvPacket
import com.pedro.rtmp.flv.FlvType
import com.pedro.rtmp.flv.audio.packet.AacPacket
import com.pedro.rtmp.flv.audio.packet.G711Packet
import com.pedro.rtmp.flv.audio.packet.OpusPacket
import com.pedro.rtmp.flv.video.packet.Av1Packet
import com.pedro.rtmp.flv.video.packet.H264Packet
import com.pedro.rtmp.flv.video.packet.H265Packet
import com.pedro.rtmp.flv.video.packet.Vp8Packet
import com.pedro.rtmp.flv.video.packet.Vp9Packet
import com.pedro.rtmp.utils.socket.RtmpSocket
import kotlinx.coroutines.isActive
import java.nio.ByteBuffer

/**
 * Created by pedro on 8/04/21.
 */
class RtmpSender(
  connectChecker: ConnectChecker,
  private val commandsManager: CommandsManager
): BaseSender(connectChecker, "RtmpSender") {

  val deliveryStats = DeliveryStats()
  @Volatile private var audioPacket: BasePacket = AacPacket()
  @Volatile private var videoPacket: BasePacket = H264Packet()
  @Volatile private var videoOwnershipEnabled = false
  private var hasVideoInfo = false
  private val videoOwnership = SenderVideoOwnership<BasePacket>()
  // BaseSender.stop calls stopImp before cancelling and joining onRun. Packetizers
  // are mutable, so defer their reset until the consumer is actually finished.
  private val packetizerResetLock = Any()
  private var senderLoopActive = false
  private data class PacketizerReset(val audio: BasePacket, val video: BasePacket, val clear: Boolean)
  private var deferredReset: PacketizerReset? = null

  /** Enabled only by the direct pipeline, which guarantees unique monotonic video PTS. */
  @Synchronized fun enableVideoOwnership() {
    synchronized(packetizerResetLock) {
      if (!videoOwnershipEnabled) {
        videoOwnershipEnabled = true
        if (hasVideoInfo) videoOwnership.install(videoPacket)
      }
    }
  }

  fun pauseVideoPublication(): Boolean {
    if (!videoOwnershipEnabled) return false
    videoOwnership.pause()
    return true
  }
  fun videoPublicationIdle(): Boolean = videoOwnershipEnabled && videoOwnership.isIdle()
  fun resumeVideoPublication() { if (videoOwnershipEnabled) videoOwnership.resume() }
  fun invalidatePausedVideoPublication() { videoOwnership.invalidatePaused() }

  fun enqueueVideo(buffer: ByteBuffer, info: MediaFrame.Info) {
    if (!videoOwnershipEnabled) {
      sendMediaFrame(buffer, info, MediaFrame.Type.VIDEO)
    } else if (running && videoOwnership.register(info.timestamp, getCacheSize().coerceAtLeast(1))) {
      sendMediaFrame(buffer, info, MediaFrame.Type.VIDEO)
    }
  }
  var socket: RtmpSocket? = null

  @Synchronized override fun setVideoInfo(sps: ByteBuffer, pps: ByteBuffer?, vps: ByteBuffer?) {
    val nextPacket = when (commandsManager.videoCodec) {
      VideoCodec.H265 -> {
        if (vps == null || pps == null) throw IllegalArgumentException("pps or vps can't be null with h265")
        H265Packet().apply { sendVideoInfo(sps, pps, vps) }
      }
      VideoCodec.AV1 -> {
        Av1Packet().apply { sendVideoInfo(sps) }
      }
      VideoCodec.H264 -> {
        if (pps == null) throw IllegalArgumentException("pps can't be null with h264")
        H264Packet().apply { sendVideoInfo(sps, pps) }
      }
      VideoCodec.VP8 -> Vp8Packet()
      VideoCodec.VP9 -> Vp9Packet().apply { sendVideoInfo(sps) }
    }
    synchronized(packetizerResetLock) {
      videoPacket = nextPacket
      hasVideoInfo = true
      if (videoOwnershipEnabled) videoOwnership.install(nextPacket)
    }
  }

  override fun setAudioInfo(sampleRate: Int, isStereo: Boolean) {
    val nextPacket = when (commandsManager.audioCodec) {
      AudioCodec.G711 -> G711Packet().apply { sendAudioInfo() }
      AudioCodec.AAC, AudioCodec.HE_AAC -> AacPacket().apply { sendAudioInfo(sampleRate, isStereo, commandsManager.audioCodec) }
      AudioCodec.OPUS -> OpusPacket().apply { sendAudioInfo(sampleRate, isStereo) }
    }
    synchronized(packetizerResetLock) { audioPacket = nextPacket }
  }

  override suspend fun onRun() {
    synchronized(packetizerResetLock) { senderLoopActive = true }
    try {
    val generation = deliveryStats.generation()
    while (scope.isActive && running) {
      val error = runCatching {
        consumeFrame { mediaFrame ->
          val owned = if (videoOwnershipEnabled && mediaFrame.type == MediaFrame.Type.VIDEO)
            videoOwnership.claim(mediaFrame.info.timestamp) ?: return@consumeFrame else null
          if (owned != null && !videoOwnership.beginPublication(owned)) return@consumeFrame
          try {
          getFlvPacket(mediaFrame, owned?.packetizer) { flvPacket ->
            // Once admitted, the permit owns the whole packetization, including
            // sequence header and every following socket write. A new format may
            // be installed concurrently, but must not truncate this publication.
            if (flvPacket.type == FlvType.VIDEO) {
              socket?.let { activeSocket ->
                val avc = flvPacket.buffer.firstOrNull()?.toInt()?.and(15) == 7
                val packetType = flvPacket.buffer.getOrNull(1)?.toInt()
                commandsManager.sendVideoPacket(flvPacket, activeSocket) { packetBytes ->
                  val size = successfulPacketWrite(deliveryStats, true, avc && packetType == 0,
                    avc && packetType == 1 && (flvPacket.buffer[0].toInt() ushr 4 and 15) == 1, generation,
                    mediaPtsUs = if (avc && packetType == 1) mediaFrame?.info?.timestamp else null) {
                    packetBytes.toLong()
                  }
                  videoFramesSent.incrementAndGet()
                  bytesSend.addAndGet(size)
                  bytesSendPerSecond.addAndGet(size)
                  if (isEnableLogs) Log.i(TAG, "wrote Video packet, size $size")
                }
              }
            } else {
              socket?.let { activeSocket ->
                val aac = flvPacket.buffer.firstOrNull()?.toInt()?.and(0xf0) == 0xa0
                val raw = flvPacket.buffer.getOrNull(1)?.toInt() == 1
                commandsManager.sendAudioPacket(flvPacket, activeSocket) { packetBytes ->
                  val size = successfulPacketWrite(deliveryStats, false, generation = generation,
                    mediaPtsUs = if (aac && raw) mediaFrame?.info?.timestamp else null) {
                    packetBytes.toLong()
                  }
                  audioFramesSent.incrementAndGet()
                  bytesSend.addAndGet(size)
                  bytesSendPerSecond.addAndGet(size)
                  if (isEnableLogs) Log.i(TAG, "wrote Audio packet, size $size")
                }
              }
            }
          }
          } finally {
            if (owned != null) videoOwnership.endPublication()
          }
        }
      }.exceptionOrNull()
      if (error != null) {
        if (error is java.util.concurrent.CancellationException || !deliveryStats.isCurrent(generation)) return
        deliveryStats.eventIfCurrent(generation, DeliveryStats.Event.WRITE_FAILED)
        val message = RtmpConnectionFailure.safeMessage(error, deliveryStats.currentStage())
        onMainThread {
          if (deliveryStats.isCurrent(generation)) connectChecker.onConnectionFailed(message)
        }
        Log.e(TAG, "RTMP send failure: $message")
        running = false
        return
      }
    }
    } finally {
      synchronized(packetizerResetLock) {
        senderLoopActive = false
        deferredReset?.let { request ->
          request.audio.reset(request.clear)
          request.video.reset(request.clear)
          deferredReset = null
        }
      }
    }
  }

  override suspend fun stopImp(clear: Boolean) {
    synchronized(packetizerResetLock) {
      videoOwnership.invalidate()
      val previous = deferredReset
      val request = PacketizerReset(audioPacket, videoPacket, previous?.clear == true || clear)
      if (senderLoopActive) {
        deferredReset = request
      } else {
        request.audio.reset(request.clear)
        request.video.reset(request.clear)
      }
    }
  }

  private suspend fun getFlvPacket(mediaFrame: MediaFrame?, packetizer: BasePacket?, callback: suspend (FlvPacket) -> Unit) {
    if (mediaFrame == null) return
    when (mediaFrame.type) {
      MediaFrame.Type.VIDEO -> (packetizer ?: videoPacket).createFlvPacket(mediaFrame) { callback(it) }
      MediaFrame.Type.AUDIO -> audioPacket.createFlvPacket(mediaFrame) { callback(it) }
    }
  }
}