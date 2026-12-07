package com.jubersaleem.mobilegamingstreamer.capture

/** Serializes a short, nonblocking PCM enqueue against input retirement.
 * Tokens identify each start, even if the same source object is restarted.
 * The forwarder must not stop/join an input, wait for a codec, or call bind or
 * invalidate; it may only attempt the bounded encoder queue offer. This fence
 * does not remove PCM already queued before invalidation or identify AAC. */
internal class AudioPcmIngressFence<S : Any, E : Any, F : Any>(private val forward: (E, F) -> Unit) {
    private data class Binding<S, E>(val source: S, val encoder: E, val token: Long)
    private var sequence = 0L
    private var binding: Binding<S, E>? = null

    @Synchronized fun bind(source: S, encoder: E): Long {
        check(sequence < Long.MAX_VALUE) { "audio input generation exhausted" }
        val token = ++sequence
        binding = Binding(source, encoder, token)
        return token
    }

    @Synchronized fun invalidate() { binding = null }

    @Synchronized fun currentGeneration(): Long = binding?.token ?: sequence.coerceAtLeast(1L)

    @Synchronized fun submit(source: S, token: Long, frame: F): Boolean {
        val current = binding ?: return false
        if (current.source !== source || current.token != token) return false
        forward(current.encoder, frame)
        return true
    }
}
