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

package com.pedro.rtmp.flv.video.packet

import android.util.Log
import com.pedro.common.VideoCodec
import com.pedro.common.frame.MediaFrame
import com.pedro.common.getStartCodeSize
import com.pedro.common.removeHeader
import com.pedro.common.removeInfo
import com.pedro.common.toByteArray
import com.pedro.common.writeUInt32
import com.pedro.rtmp.flv.BasePacket
import com.pedro.rtmp.flv.FlvPacket
import com.pedro.rtmp.flv.FlvType
import com.pedro.rtmp.flv.video.VideoDataType
import com.pedro.rtmp.flv.video.VideoFormat
import com.pedro.rtmp.flv.video.VideoNalType
import com.pedro.rtmp.flv.video.config.VideoSpecificConfigAVC
import java.nio.ByteBuffer
import kotlin.experimental.and

/**
 * Created by pedro on 8/04/21.
 *
 * ISO 14496-15
 */
class H264Packet: BasePacket() {

  private val TAG = "H264Packet"

  private val header = ByteArray(5)
  private val naluSize = 4
  //first time we need send video config
  private var configSend = false

  private var videoInfo: List<ByteBuffer>? = null

  enum class Type(val value: Byte) {
    SEQUENCE(0x00), NALU(0x01), EO_SEQ(0x02)
  }

  fun sendVideoInfo(sps: ByteBuffer, pps: ByteBuffer) {
    videoInfo = listOf(sps.removeHeader(), pps.removeHeader())
  }

  override suspend fun createFlvPacket(
    mediaFrame: MediaFrame,
    callback: suspend (FlvPacket) -> Unit
  ) {
    val videoInfo = this.videoInfo
    if (videoInfo == null) {
      Log.e(TAG, "waiting for a valid sps and pps")
      return
    }

    val fixedBuffer = mediaFrame.data.removeInfo(mediaFrame.info)
    val ts = mediaFrame.info.timestamp / 1000
    //header is 5 bytes length:
    //4 bits FrameType, 4 bits CodecID
    //1 byte AVCPacketType
    //3 bytes CompositionTime, the cts.
    val cts = 0
    header[2] = (cts shr 16).toByte()
    header[3] = (cts shr 8).toByte()
    header[4] = cts.toByte()

    fixedBuffer.rewind()
    val nals = extractAccessUnitNals(fixedBuffer)
    if (nals.isEmpty()) return

    // In-band SPS/PPS are redundant with the AVCC sequence header, but they can
    // share an access unit with an IDR slice. Filter only the parameter-set NALs
    // and inspect every remaining NAL for IDR: inspecting nals[0] used to drop
    // the whole IDR access unit (or tag it as an inter frame) whenever a codec
    // emitted AUD/SEI/SPS/PPS before the picture slice.
    val pictureNals = nals.filter { nal ->
      val kind = (nal.get(0) and 0x1F).toInt()
      kind != VideoNalType.SPS.value && kind != VideoNalType.PPS.value
    }
    if (pictureNals.isEmpty()) return

    var buffer: ByteArray
    if (!configSend) {
      header[0] = ((VideoDataType.KEYFRAME.value shl 4) or VideoFormat.AVC.value).toByte()
      header[1] = Type.SEQUENCE.value

      val config = VideoSpecificConfigAVC(videoInfo[0].toByteArray(), videoInfo[1].toByteArray())
      buffer = ByteArray(config.size + header.size)
      config.write(buffer, header.size)
      System.arraycopy(header, 0, buffer, 0, header.size)
      callback(FlvPacket(buffer, ts, buffer.size, FlvType.VIDEO))
      configSend = true
    }

    val size = pictureNals.sumOf { it.capacity() }
    buffer = ByteArray(header.size + size + naluSize * pictureNals.size)

    val hasIdr = mediaFrame.info.isKeyFrame ||
      pictureNals.any { ((it.get(0) and 0x1F).toInt()) == VideoNalType.IDR.value }
    val nalType = if (hasIdr) VideoDataType.KEYFRAME.value else VideoDataType.INTER_FRAME.value
    header[0] = ((nalType shl 4) or VideoFormat.AVC.value).toByte()
    header[1] = Type.NALU.value
    var offset = header.size
    pictureNals.forEach {
      val nalSize = it.capacity()
      buffer.writeUInt32(offset, nalSize)
      it.get(buffer, offset + naluSize, nalSize)
      offset += naluSize + nalSize
    }
    System.arraycopy(header, 0, buffer, 0, header.size)
    callback(FlvPacket(buffer, ts, buffer.size, FlvType.VIDEO))
  }


  /**
   * Annex-B split that preserves AUD/SEI NALs preceding a picture slice.
   * Upstream NalReader unconditionally drops AUD/SEI, which loses access-unit
   * framing and breaks IDR detection when an encoder emits them before IDR.
   */
  private fun extractAccessUnitNals(buffer: ByteBuffer): List<ByteBuffer> {
    val array = buffer.array()
    val offset = buffer.arrayOffset()
    val start = offset + buffer.position()
    val limit = offset + buffer.limit()
    val units = ArrayList<ByteBuffer>()
    var payloadStart = -1
    var i = start
    while (i < limit - 2) {
      if (array[i] == 0.toByte() && array[i + 1] == 0.toByte() && array[i + 2] == 1.toByte()) {
        val previousPayloadEnd = if (i > start && array[i - 1] == 0.toByte()) i - 1 else i
        if (payloadStart != -1 && previousPayloadEnd > payloadStart) {
          val nal = buffer.duplicate()
          nal.position(payloadStart - offset)
          nal.limit(previousPayloadEnd - offset)
          units.add(nal.slice())
        }
        payloadStart = i + 3
        i += 3
      } else {
        i++
      }
    }
    if (payloadStart != -1 && payloadStart < limit) {
      val nal = buffer.duplicate()
      nal.position(payloadStart - offset)
      nal.limit(limit - offset)
      units.add(nal.slice())
    }
    if (units.isEmpty()) units.add(buffer)
    return units
  }

  override fun reset(resetInfo: Boolean) {
    if (resetInfo) videoInfo = null
    configSend = false
  }
}