package com.pedro.rtmp.utils.socket
import java.util.concurrent.CountDownLatch
class RtmpSocket {
    val videoEntered = CountDownLatch(1)
    val resumeVideo = CountDownLatch(1)
    val videoWritten = CountDownLatch(1)
    val secondVideoWritten = CountDownLatch(1)
    val videoCount = java.util.concurrent.atomic.AtomicInteger()
    val audioEntered = CountDownLatch(1)
    val resumeAudio = CountDownLatch(1)
    val audioWritten = CountDownLatch(1)
    val secondAudioWritten = CountDownLatch(1)
    val thirdAudioWritten = CountDownLatch(1)
    val audioCount = java.util.concurrent.atomic.AtomicInteger()
}
