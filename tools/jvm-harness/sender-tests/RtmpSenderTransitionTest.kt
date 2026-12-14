package com.pedro.rtmp.rtmp

import com.pedro.common.ConnectChecker
import com.pedro.common.frame.MediaFrame
import com.pedro.rtmp.utils.socket.RtmpSocket
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import com.pedro.rtmp.flv.video.packet.PacketResetProbe
import com.jubersaleem.mobilegamingstreamer.capture.VideoPublicationBatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch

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
            val batch = checkNotNull(VideoPublicationBatch.acquire(listOf(sender),
                pause = { it.pauseVideoPublication() }, idle = { it.videoPublicationIdle() },
                resume = { it.resumeVideoPublication() }, invalidate = { it.invalidatePausedVideoPublication() }))
            assertTrue(batch.commit { true })
            sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(6)), ByteBuffer.wrap(byteArrayOf(7)), null)
            socket.resumeAudio.countDown()
            assertTrue(socket.audioWritten.await(5, TimeUnit.SECONDS))
            // FIFO sentinel: its audio write proves the prior video was consumed.
            sender.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(8)), MediaFrame.Info(103), MediaFrame.Type.AUDIO)
            // Sender's successful-write counters are exposed by DeliveryStats.
            // The second audio completion is checked by the stub's event counter below.
            assertTrue(socket.secondAudioWritten.await(5, TimeUnit.SECONDS))
            assertTrue(sender.deliveryStats.readinessSnapshot().videoPackets == 2L)
        } finally { socket.resumeVideo.countDown(); socket.resumeAudio.countDown(); sender.stopForTest() }
    }
    @Test fun formatRefreshDoesNotTruncateAnAlreadyStartedPublication() = runBlocking {
        val sender = RtmpSender(object : ConnectChecker { override fun onConnectionFailed(reason: String) { error(reason) } }, CommandsManager())
        val socket = RtmpSocket(); sender.socket = socket
        sender.enableVideoOwnership()
        sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(1)), ByteBuffer.wrap(byteArrayOf(2)), null)
        sender.deliveryStats.reset(); sender.startForTest()
        try {
            sender.enqueueVideo(ByteBuffer.wrap(byteArrayOf(3)), MediaFrame.Info(100))
            assertTrue(socket.videoEntered.await(5, TimeUnit.SECONDS))
            // Configuration refresh while the sequence-header write is blocked.
            sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(4)), ByteBuffer.wrap(byteArrayOf(5)), null)
            assertTrue(sender.pauseVideoPublication())
            assertFalse(sender.videoPublicationIdle())
            socket.resumeVideo.countDown()
            assertTrue(socket.secondVideoWritten.await(5, TimeUnit.SECONDS))
            // The first admitted frame must finish both config and NAL writes.
            sender.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(6)), MediaFrame.Info(101), MediaFrame.Type.AUDIO)
            assertTrue(socket.audioEntered.await(5, TimeUnit.SECONDS))
            assertTrue(sender.videoPublicationIdle())
        } finally { socket.resumeVideo.countDown(); socket.resumeAudio.countDown(); sender.stopForTest() }
    }
    @Test fun disposalDefersPacketizerResetUntilBlockedConsumerReturns() = runBlocking {
        val sender = RtmpSender(object : ConnectChecker { override fun onConnectionFailed(reason: String) { error(reason) } }, CommandsManager())
        val socket = RtmpSocket(); sender.socket = socket
        sender.enableVideoOwnership()
        sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(1)), ByteBuffer.wrap(byteArrayOf(2)), null)
        sender.deliveryStats.reset(); sender.startForTest()
        sender.enqueueVideo(ByteBuffer.wrap(byteArrayOf(3)), MediaFrame.Info(100))
        assertTrue(socket.videoEntered.await(5, TimeUnit.SECONDS))
        val videoResets = PacketResetProbe.videoResets.get()
        val audioResets = PacketResetProbe.audioResets.get()
        val stop = async(Dispatchers.IO) { sender.stopForTest() }
        try {
            assertTrue(sender.stopImpReturned.await(5, TimeUnit.SECONDS))
            assertTrue(PacketResetProbe.videoResets.get() == videoResets)
            assertTrue(PacketResetProbe.audioResets.get() == audioResets)
            sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(7)), ByteBuffer.wrap(byteArrayOf(8)), null)
            val replacement = PacketResetProbe.lastCreatedVideo
            socket.resumeVideo.countDown()
            stop.await()
            assertFalse(PacketResetProbe.resetVideoObjects.contains(replacement))
        } finally { socket.resumeVideo.countDown(); socket.resumeAudio.countDown(); stop.await() }
        assertTrue(PacketResetProbe.videoResets.get() == videoResets + 1)
        assertTrue(PacketResetProbe.audioResets.get() == audioResets + 1)
    }
    @Test fun blockedDestinationDoesNotHoldIndependentSenderOrItsAudio() = runBlocking {
        fun sender() = RtmpSender(object : ConnectChecker { override fun onConnectionFailed(reason: String) { error(reason) } }, CommandsManager()).apply {
            enableVideoOwnership()
            setVideoInfo(ByteBuffer.wrap(byteArrayOf(1)), ByteBuffer.wrap(byteArrayOf(2)), null)
            deliveryStats.reset(); startForTest()
        }
        val a = sender(); val b = sender()
        val sa = RtmpSocket(); val sb = RtmpSocket(); a.socket = sa; b.socket = sb
        try {
            a.enqueueVideo(ByteBuffer.wrap(byteArrayOf(3)), MediaFrame.Info(100))
            b.enqueueVideo(ByteBuffer.wrap(byteArrayOf(4)), MediaFrame.Info(100))
            assertTrue(sa.videoEntered.await(5, TimeUnit.SECONDS))
            assertTrue(sb.videoEntered.await(5, TimeUnit.SECONDS))
            sb.resumeVideo.countDown()
            assertTrue(sb.secondVideoWritten.await(5, TimeUnit.SECONDS))
            b.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(5)), MediaFrame.Info(101), MediaFrame.Type.AUDIO)
            assertTrue(sb.audioEntered.await(5, TimeUnit.SECONDS))
            sb.resumeAudio.countDown()
            assertTrue(sb.audioWritten.await(5, TimeUnit.SECONDS))
            fun acquire() = VideoPublicationBatch.acquire(listOf(a, b),
                pause = { it.pauseVideoPublication() }, idle = { it.videoPublicationIdle() },
                resume = { it.resumeVideoPublication() }, invalidate = { it.invalidatePausedVideoPublication() })
            // The very same group barrier used by OutputPipeline refuses to
            // invalidate either sender while A owns a socket write.
            assertTrue(acquire() == null)
            sa.resumeVideo.countDown()
            assertTrue(sa.secondVideoWritten.await(5, TimeUnit.SECONDS))
            // FIFO audio proves A has completed its video permit, not just its write.
            a.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(6)), MediaFrame.Info(101), MediaFrame.Type.AUDIO)
            assertTrue(sa.audioEntered.await(5, TimeUnit.SECONDS))
            sa.resumeAudio.countDown(); assertTrue(sa.audioWritten.await(5, TimeUnit.SECONDS))
            val changedOwner = checkNotNull(acquire())
            assertFalse(changedOwner.commit { it !== b })
            changedOwner.cancel() // reconnect/candidate failure: retain both old packetizers
            a.enqueueVideo(ByteBuffer.wrap(byteArrayOf(6)), MediaFrame.Info(102))
            b.enqueueVideo(ByteBuffer.wrap(byteArrayOf(6)), MediaFrame.Info(102))
            a.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(6)), MediaFrame.Info(103), MediaFrame.Type.AUDIO)
            b.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(6)), MediaFrame.Info(103), MediaFrame.Type.AUDIO)
            assertTrue(sa.secondAudioWritten.await(5, TimeUnit.SECONDS))
            assertTrue(sb.secondAudioWritten.await(5, TimeUnit.SECONDS))
            assertTrue(sa.videoCount.get() == 4); assertTrue(sb.videoCount.get() == 4)
            val replacement = checkNotNull(acquire())
            assertTrue(replacement.commit { true })
            a.setVideoInfo(ByteBuffer.wrap(byteArrayOf(7)), ByteBuffer.wrap(byteArrayOf(8)), null)
            b.setVideoInfo(ByteBuffer.wrap(byteArrayOf(7)), ByteBuffer.wrap(byteArrayOf(8)), null)
            a.enqueueVideo(ByteBuffer.wrap(byteArrayOf(9)), MediaFrame.Info(104))
            b.enqueueVideo(ByteBuffer.wrap(byteArrayOf(9)), MediaFrame.Info(104))
            a.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(10)), MediaFrame.Info(105), MediaFrame.Type.AUDIO)
            b.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(10)), MediaFrame.Info(105), MediaFrame.Type.AUDIO)
            assertTrue(sa.thirdAudioWritten.await(5, TimeUnit.SECONDS))
            assertTrue(sb.thirdAudioWritten.await(5, TimeUnit.SECONDS))
            assertTrue(sa.videoCount.get() == 6); assertTrue(sb.videoCount.get() == 6)
        } finally {
            sa.resumeVideo.countDown(); sa.resumeAudio.countDown()
            sb.resumeVideo.countDown(); sb.resumeAudio.countDown()
            a.stopForTest(); b.stopForTest()
        }
    }
    @Test fun dequeuedOldFrameCannotUseReplacementPacketizer() = runBlocking {
        val sender = RtmpSender(object : ConnectChecker { override fun onConnectionFailed(reason: String) { error(reason) } }, CommandsManager())
        val socket = RtmpSocket(); sender.socket = socket
        val dequeued = CountDownLatch(1); val resume = CountDownLatch(1)
        sender.onDequeuedForTest = { frame ->
            if (frame.type == MediaFrame.Type.VIDEO && frame.info.timestamp == 100L) {
                dequeued.countDown(); check(resume.await(5, TimeUnit.SECONDS))
            }
        }
        sender.enableVideoOwnership()
        sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(1)), ByteBuffer.wrap(byteArrayOf(2)), null)
        sender.deliveryStats.reset(); sender.startForTest()
        try {
            sender.enqueueVideo(ByteBuffer.wrap(byteArrayOf(3)), MediaFrame.Info(100))
            assertTrue(dequeued.await(5, TimeUnit.SECONDS))
            val batch = checkNotNull(VideoPublicationBatch.acquire(listOf(sender),
                pause = { it.pauseVideoPublication() }, idle = { it.videoPublicationIdle() },
                resume = { it.resumeVideoPublication() }, invalidate = { it.invalidatePausedVideoPublication() }))
            assertTrue(batch.commit { true })
            sender.setVideoInfo(ByteBuffer.wrap(byteArrayOf(4)), ByteBuffer.wrap(byteArrayOf(5)), null)
            sender.enqueueVideo(ByteBuffer.wrap(byteArrayOf(6)), MediaFrame.Info(101))
            sender.sendMediaFrame(ByteBuffer.wrap(byteArrayOf(7)), MediaFrame.Info(102), MediaFrame.Type.AUDIO)
            socket.resumeVideo.countDown(); socket.resumeAudio.countDown(); resume.countDown()
            assertTrue(socket.audioWritten.await(5, TimeUnit.SECONDS))
            // Only the new frame produced its sequence header and NAL packet.
            assertTrue(socket.videoCount.get() == 2)
        } finally { resume.countDown(); socket.resumeVideo.countDown(); socket.resumeAudio.countDown(); sender.stopForTest() }
    }
    @Test fun emptyDestinationGroupCannotCommitAReplacement() {
        val batch = VideoPublicationBatch.acquire(emptyList<RtmpSender>(),
            pause = { error("no destination") }, idle = { error("no destination") },
            resume = { error("no destination") }, invalidate = { error("no destination") })
        assertTrue(batch == null)
    }
}
