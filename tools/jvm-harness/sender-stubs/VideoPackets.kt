package com.pedro.rtmp.flv.video.packet
import com.pedro.common.frame.MediaFrame
import com.pedro.rtmp.flv.*
import java.nio.ByteBuffer
object PacketResetProbe {
    val videoResets = java.util.concurrent.atomic.AtomicInteger()
    val audioResets = java.util.concurrent.atomic.AtomicInteger()
    val resetVideoObjects = java.util.concurrent.CopyOnWriteArrayList<Any>()
    @Volatile var lastCreatedVideo: Any? = null
}
open class VideoPacket : BasePacket() {
    init { PacketResetProbe.lastCreatedVideo = this }
    fun sendVideoInfo(a: ByteBuffer, b: ByteBuffer? = null, c: ByteBuffer? = null) {}
    override suspend fun createFlvPacket(mediaFrame: MediaFrame, callback: suspend (FlvPacket) -> Unit) {
        callback(FlvPacket(byteArrayOf(0x17, 0), type = FlvType.VIDEO))
        callback(FlvPacket(byteArrayOf(0x17, 1), type = FlvType.VIDEO))
    }
    override fun reset(resetInfo: Boolean) { PacketResetProbe.videoResets.incrementAndGet(); PacketResetProbe.resetVideoObjects.add(this) }
}
class H264Packet : VideoPacket()
class H265Packet : VideoPacket()
class Av1Packet : VideoPacket()
class Vp8Packet : VideoPacket()
class Vp9Packet : VideoPacket()
