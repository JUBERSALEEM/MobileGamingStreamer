package com.jubersaleem.mobilegamingstreamer.direct

/** Presentation is separate from RTMP counters: ingest is not publication. */
object DirectPublicationStatus {
    private const val WAITING = "Starting broadcast: YouTube confirmation pending"
    private const val FAILED = "YouTube publication failed"

    fun message(source: String, isDirect: Boolean, confirmed: Boolean, phase: String): String {
        if (!isDirect) return source
        val publicationLine = source.startsWith("LIVE") || source.startsWith(WAITING) || source.startsWith(FAILED)
        if (!publicationLine) return source // Never hide capture failures, reconnects or STOP.
        if (confirmed) return if (source.startsWith("LIVE")) source else "LIVE • YouTube confirmed by API"
        return if (phase == DirectLifecycle.DirectPhase.FAILED)
            "$FAILED • RTMP traffic is not proof of a live broadcast"
        else "$WAITING • RTMP delivery only"
    }
}
