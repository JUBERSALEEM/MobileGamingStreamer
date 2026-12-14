package com.pedro.rtmp.rtmp

import com.pedro.common.ConnectChecker
import com.pedro.common.frame.MediaFrame
import com.pedro.rtmp.utils.socket.RtmpSocket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/** Runs the real RtmpSender with deterministic fake queue/packetizer/socket dependencies. */
class RtmpSenderTransitionTest {
    @Test fun pausedSocketWriteMakesReplacementFailUntilItFinishesAndAudioSurvives() = runBlocking {
        val sender = RtmpSender(object : ConnectChecker { override fun onConnectionFailed(reason: String) { error(reason) } }, CommandsManager())
        val socket = RtmpSocket(); sender.socket = socket
        sender.enableVideoOwnership()
        sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(1)), ByteBuffer.wrap(byteArrayOf(2)), null)
        sender.deliveryStats.reset(); sender.startForTest()
        try {
            sender.enqueueVideo(ByteBuffer.wrap(byteArrayOf(3)), MediaFrame.Info(100))
            assertTrue(socket.videoEntered.await(5, TimeUnit.SECONDS))
            assertTrue(sender.pauseVideoPublication())
            assertFalse(sender.videoPublicationIdle())
            sender.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(4)), MediaFrame.Info(101), MediaFrame.Type.AUDIO)
            sender.resumeVideoPublication()
            socket.resumeVideo.countDown()
            assertTrue(socket.videoWritten.await(5, TimeUnit.SECONDS))
            assertTrue(socket.audioEntered.await(5, TimeUnit.SECONDS))
            socket.resumeAudio.countDown()
            assertTrue(socket.audioWritten.await(5, TimeUnit.SECONDS))
            assertTrue(sender.pauseVideoPublication())
            assertTrue(sender.videoPublicationIdle())
            sender.invalidatePausedVideoPublication()
        } finally { socket.resumeVideo.countDown(); sender.stopForTest() }
    }
    @Test fun oldQueuedVideoIsNotPacketizedWithNewConfigWhileAudioRemainsQueued() = runBlocking {
        val sender = RtmpSender(object : ConnectChecker { override fun onConnectionFailed(reason: String) { error(reason) } }, CommandsManager())
        val socket = RtmpSocket(); sender.socket = socket
        sender.enableVideoOwnership()
        sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(1)), ByteBuffer.wrap(byteArrayOf(2)), null)
        sender.deliveryStats.reset(); sender.startForTest()
        try {
            sender.enqueueVideo(ByteBuffer.wrap(byteArrayOf(3)), MediaFrame.Info(100))
            assertTrue(socket.videoEntered.await(5, TimeUnit.SECONDS))
            sender.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(4)), MediaFrame.Info(101), MediaFrame.Type.AUDIO)
            sender.enqueueVideo(ByteBuffer.wrap(byteArrayOf(5)), MediaFrame.Info(102))
            socket.resumeVideo.countDown()
            assertTrue(socket.audioEntered.await(5, TimeUnit.SECONDS))
            assertTrue(sender.pauseVideoPublication())
            assertTrue(sender.videoPublicationIdle())
            sender.invalidatePausedVideoPublication()
            sender.resumeVideoPublication()
            sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(6)), ByteBuffer.wrap(byteArrayOf(7)), null)
            socket.resumeAudio.countDown()
            assertTrue(socket.audioWritten.await(5, TimeUnit.SECONDS))
            // FIFO sentinel: its audio write proves the prior video was consumed.
            sender.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(8)), MediaFrame.Info(103), MediaFrame.Type.AUDIO)
            // Sender's successful-write counters are exposed by DeliveryStats.
            // The second audio completion is checked by the stub's event counter below.
            assertTrue(socket.secondAudioWritten.await(5, TimeUnit.SECONDS))
            assertTrue(sender.deliveryStats.readinessSnapshot().videoPackets == 1L)
        } finally { socket.resumeVideo.countDown(); socket.resumeAudio.countDown(); sender.stopForTest() }
    }
}
