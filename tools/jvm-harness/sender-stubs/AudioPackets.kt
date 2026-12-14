package com.pedro.rtmp.flv.audio.packet
import com.pedro.common.frame.MediaFrame
import com.pedro.rtmp.flv.*
open class AudioPacket : BasePacket() {
    fun sendAudioInfo() {}
    fun sendAudioInfo(rate: Int, stereo: Boolean, codec: com.pedro.common.AudioCodec = com.pedro.common.AudioCodec.AAC) {}
    override suspend fun createFlvPacket(mediaFrame: MediaFrame, callback: suspend (FlvPacket) -> Unit) {
        callback(FlvPacket(byteArrayOf(0xaf.toByte(), 1), type = FlvType.AUDIO))
    }
    override fun reset(resetInfo: Boolean) { com.pedro.rtmp.flv.video.packet.PacketResetProbe.audioResets.incrementAndGet() }
}
class AacPacket : AudioPacket()
class G711Packet : AudioPacket()
class OpusPacket : AudioPacket()
