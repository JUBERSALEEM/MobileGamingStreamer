package com.jubersaleem.mobilegamingstreamer.capture

/** Owned codec bytes; never retain MediaCodec's output-format buffers in a sender.
 * A configuration belongs to exactly one codec generation. */
internal class EncoderVideoConfig(val generation: Long, val sps: ByteArray, val pps: ByteArray) {
    fun forGeneration(expected: Long): EncoderVideoConfig? = if (generation == expected) this else null
}
