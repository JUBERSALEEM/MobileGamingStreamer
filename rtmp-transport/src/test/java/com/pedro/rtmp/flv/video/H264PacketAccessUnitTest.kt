package com.pedro.rtmp.flv.video

import com.pedro.common.frame.MediaFrame
import com.pedro.rtmp.flv.FlvType
import com.pedro.rtmp.flv.video.packet.H264Packet
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/**
 * Phase 03B: an AVC access unit may begin with AUD/SEI/SPS/PPS before its
 * IDR slice. Parameter sets are already carried by the AVCC sequence header,
 * but they must never cause the picture slices in the same access unit to be
 * dropped or mislabelled as inter frames.
 */
class H264PacketAccessUnitTest {

  private val sps = byteArrayOf(103, 100, 0, 30, -84, -76, 15, 2, -115, 53, 2, 2, 2, 7, -117, 23, 8)
  private val pps = byteArrayOf(104, -18, 13, -117)

  private val startCode = byteArrayOf(0, 0, 0, 1)

  private fun annexB(vararg nals: ByteArray): ByteArray = buildList<Byte> {
    for (nal in nals) {
      addAll(startCode.toList())
      addAll(nal.toList())
    }
  }.toByteArray()

  private suspend fun send(packet: H264Packet, bytes: ByteArray, isKeyFrame: Boolean, timestamp: Long): List<ByteArray> {
    val frames = mutableListOf<ByteArray>()
    val info = MediaFrame.Info(0, bytes.size, timestamp, isKeyFrame)
    packet.createFlvPacket(MediaFrame(ByteBuffer.wrap(bytes), info, MediaFrame.Type.VIDEO)) {
      assertEquals(FlvType.VIDEO, it.type)
      frames.add(it.buffer)
    }
    return frames
  }

  private fun prepare(): H264Packet = H264Packet().apply {
    sendVideoInfo(ByteBuffer.wrap(sps), ByteBuffer.wrap(pps))
  }

  @Test
  fun inBandSpsPpsBeforeIdrDoNotDropTheIdrFrame() = runTest {
    val idr = byteArrayOf(0x65, 0x11, 0x22, 0x33)
    val frames = send(prepare(), annexB(sps, pps, idr), isKeyFrame = false, timestamp = 1_000_000L)
    assertEquals(2, frames.size)
    assertEquals(0x17.toByte(), frames[1][0]) // keyframe FLV tag
    assertEquals(0x01.toByte(), frames[1][1]) // AVC NALU
    // 5-byte FLV header + 4-byte AVCC length + IDR payload, no SPS/PPS NALs.
    assertEquals(5 + 4 + idr.size, frames[1].size)
    assertEquals(idr.size, ((frames[1][5].toInt() and 0xFF) shl 24) or
      ((frames[1][6].toInt() and 0xFF) shl 16) or
      ((frames[1][7].toInt() and 0xFF) shl 8) or (frames[1][8].toInt() and 0xFF))
  }

  @Test
  fun leadingAudOrSeiBeforeIdrStillTagsAKeyframe() = runTest {
    for (prefix in listOf(byteArrayOf(0x09, 0x10), byteArrayOf(0x06, 0x05, 0xAB.toByte()))) {
      val idr = byteArrayOf(0x65, 0xAA.toByte(), 0xBB.toByte())
      val frames = send(prepare(), annexB(prefix, idr), isKeyFrame = false, timestamp = 2_000_000L)
      assertEquals(2, frames.size)
      assertEquals(0x17.toByte(), frames[1][0])
      assertEquals(5 + 4 + prefix.size + 4 + idr.size, frames[1].size)
    }
  }

  @Test
  fun parameterSetOnlyAccessUnitProducesNoPicturePacket() = runTest {
    val frames = send(prepare(), annexB(sps, pps), isKeyFrame = false, timestamp = 3_000_000L)
    assertTrue(frames.isEmpty())
  }

  @Test
  fun plainInterFrameRemainsInterFrame() = runTest {
    val slice = byteArrayOf(0x41, 0x99.toByte(), 0x88.toByte())
    val frames = send(prepare(), annexB(slice), isKeyFrame = false, timestamp = 4_000_000L)
    assertEquals(2, frames.size)
    assertEquals(0x27.toByte(), frames[1][0])
  }
}
