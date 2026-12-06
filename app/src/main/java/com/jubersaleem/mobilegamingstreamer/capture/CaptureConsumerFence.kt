package com.jubersaleem.mobilegamingstreamer.capture

/** Callback identity, not timestamp or callback arrival order, identifies the
 * active BufferQueue. The queue's owner invalidates before retiring it. */
internal class CaptureConsumerFence<T : Any> {
    private var current: T? = null
    @Synchronized fun replace(consumer: T?) { current = consumer }
    @Synchronized fun accepts(consumer: T): Boolean = current === consumer
}
