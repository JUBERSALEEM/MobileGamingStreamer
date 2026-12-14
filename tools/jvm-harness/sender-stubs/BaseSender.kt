package com.pedro.common.base
import com.pedro.common.ConnectChecker
import com.pedro.common.frame.MediaFrame
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicLong
abstract class BaseSender(protected val connectChecker: ConnectChecker, protected val TAG: String) {
    @Volatile protected var running = false
    protected val scope = CoroutineScope(Dispatchers.IO)
    protected val videoFramesSent = AtomicLong(); protected val audioFramesSent = AtomicLong()
    protected val bytesSend = AtomicLong(); protected val bytesSendPerSecond = AtomicLong()
    protected var isEnableLogs = false
    private val queue = LinkedBlockingQueue<MediaFrame>(16)
    private var job: Job? = null
    val stopImpReturned = java.util.concurrent.CountDownLatch(1)
    var onDequeuedForTest: ((MediaFrame) -> Unit)? = null
    abstract fun setVideoInfo(sps: ByteBuffer, pps: ByteBuffer?, vps: ByteBuffer?)
    abstract fun setAudioInfo(sampleRate: Int, isStereo: Boolean)
    protected abstract suspend fun onRun()
    protected abstract suspend fun stopImp(clear: Boolean = true)
    fun sendMediaFrame(buffer: ByteBuffer, info: MediaFrame.Info, type: MediaFrame.Type) {
        if (running) queue.offer(MediaFrame(buffer.duplicate(), info, type))
    }
    protected suspend fun consumeFrame(consumer: suspend (MediaFrame) -> Unit) {
        val frame = runInterruptible(Dispatchers.IO) { queue.take() }
        onDequeuedForTest?.invoke(frame)
        consumer(frame)
    }
    fun getCacheSize(): Int = 16
    fun startForTest() { running = true; job = scope.launch { onRun() } }
    suspend fun stopForTest() { running = false; stopImp(true); stopImpReturned.countDown(); job?.cancelAndJoin() }
}
