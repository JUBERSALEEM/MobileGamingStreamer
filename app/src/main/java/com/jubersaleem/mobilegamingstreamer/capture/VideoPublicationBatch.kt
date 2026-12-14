package com.jubersaleem.mobilegamingstreamer.capture

/** Video-only barrier across every transport sharing a codec. The caller serializes
 * membership/client changes with acquisition and commit. Existing publications
 * include packetization and socket writes; audio does not use this barrier. */
internal class VideoPublicationBatch<T : Any> private constructor(
    val entries: List<T>,
    private val idle: (T) -> Boolean,
    private val resume: (T) -> Unit,
    private val invalidate: (T) -> Unit
) {
    private var finished = false

    /** Recheck all owners and writers before invalidating any of them. */
    fun commit(isCurrent: (T) -> Boolean): Boolean {
        check(!finished)
        if (!entries.all { isCurrent(it) && idle(it) }) return false
        entries.forEach(invalidate)
        finished = true
        entries.forEach(resume)
        return true
    }

    fun cancel() {
        if (finished) return
        finished = true
        entries.forEach(resume)
    }

    companion object {
        fun <T : Any> acquire(entries: List<T>, pause: (T) -> Boolean,
            idle: (T) -> Boolean, resume: (T) -> Unit,
            invalidate: (T) -> Unit): VideoPublicationBatch<T>? {
            // A vanished group is not a successfully quiesced group. Never
            // transfer a shared codec after all destinations disappeared.
            if (entries.isEmpty()) return null
            val paused = ArrayList<T>(entries.size)
            var acquired = false
            try {
                for (entry in entries) {
                    if (!pause(entry)) return null
                    paused.add(entry)
                }
                if (!paused.all(idle)) return null
                acquired = true
                return VideoPublicationBatch(paused.toList(), idle, resume, invalidate)
            } finally {
                if (!acquired) paused.forEach(resume)
            }
        }
    }
}
