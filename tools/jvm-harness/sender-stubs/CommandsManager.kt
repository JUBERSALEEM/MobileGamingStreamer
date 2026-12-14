package com.pedro.rtmp.rtmp
import com.pedro.common.*
import com.pedro.rtmp.flv.FlvPacket
import com.pedro.rtmp.utils.socket.RtmpSocket
import java.util.concurrent.TimeUnit
class CommandsManager {
    var videoCodec = VideoCodec.H264
    var audioCodec = AudioCodec.AAC
    suspend fun sendVideoPacket(packet: FlvPacket, socket: RtmpSocket): Int {
        socket.videoEntered.countDown()
        check(socket.resumeVideo.await(5, TimeUnit.SECONDS))
        if (socket.videoCount.incrementAndGet() == 1) socket.videoWritten.countDown()
        else socket.secondVideoWritten.countDown()
        return 2
    }
    suspend fun sendAudioPacket(packet: FlvPacket, socket: RtmpSocket): Int {
        socket.audioEntered.countDown()
        check(socket.resumeAudio.await(5, TimeUnit.SECONDS))
        when (socket.audioCount.incrementAndGet()) {
            1 -> socket.audioWritten.countDown()
            2 -> socket.secondAudioWritten.countDown()
            else -> socket.thirdAudioWritten.countDown()
        }
        return 2
    }
}
