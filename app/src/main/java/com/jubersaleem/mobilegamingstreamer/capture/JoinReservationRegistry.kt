package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Part 4 — concurrent-join capacity reservations for a single session.
 *
 * A live join (secondary output, extra output) holds a reservation from the moment
 * the candidate is admitted-but-not-committed until the destination is committed,
 * failed, cancelled, rolled back, removed or the session shuts down. This registry
 * makes that bounded and identity-fenced:
 *
 * - the reservation's session identity and origin (sessionId) are frozen at
 *   acquisition; a token from a DIFFERENT session can never release anything here;
 * - a token is released EXACTLY once — double or foreign release is refused;
 * - a destination id is refused while held by another in-flight join;
 * - the total reservations held in this session never exceed [maxDestinations];
 * - acquisition and release are one short synchronized section each — no lock is
 *   ever held across codec, EGL or network work.
 *
 * Pure Kotlin, no Android dependencies — the service owns the lifecycle edges.
 */
internal class JoinReservationRegistry(
    val sessionId: Long,
    val maxDestinations: Int
) {
    init {
        require(maxDestinations > 0) { "maxDestinations must be > 0" }
    }

    /** Identity-fenced token representing one in-flight join reservation. Never reused. */
    class Token(val id: String, val destinationId: String, val sessionId: Long, val configGeneration: Long) {
        init {
            require(sessionId > 0L) { "sessionId must be > 0" }
            require(destinationId.isNotBlank()) { "destinationId must not be blank" }
        }

        /** A token from a different session is never valid here. */
        fun isForeign(sessionId: Long): Boolean = this.sessionId != sessionId
    }

    private val lock = Any()
    private var counter = 0L
    private val heldByToken = java.util.HashMap<String, String>() // token.id -> destinationId
    private val heldByDest = java.util.HashMap<String, String>()   // destinationId -> token.id
    private val generationsByToken = java.util.HashMap<String, Long>()

    /** Atomically take a reservation for [destinationId]. Null when refused. */
    fun tryAcquire(destinationId: String, configGeneration: Long): Token? = synchronized(lock) {
        if (destinationId in heldByDest) return null
        if (heldByToken.size >= maxDestinations) return null
        val seq = ++counter
        val id = "join-$seq"
        val token = Token(id, destinationId, sessionId, configGeneration)
        heldByToken[id] = destinationId
        heldByDest[destinationId] = id
        generationsByToken[id] = configGeneration
        token
    }

    /**
     * Is the token still held, and does the session's live config generation match?
     * This is the revalidation run between acquisition and the transaction commit.
     */
    fun isValid(token: Token?, currentConfigGeneration: Long?): Boolean = synchronized(lock) {
        if (token == null) return false
        if (token.sessionId != sessionId) return false
        if (token.id !in heldByToken) return false
        if (generationsByToken[token.id] != currentConfigGeneration) return false
        true
    }

    /**
     * Release [token]. True exactly once per reservation. False for a token that is
     * not held here (never acquired, already released, foreign, or a different
     * session's) — release is idempotent by construction.
     */
    fun release(token: Token?): Boolean = synchronized(lock) {
        if (token == null) return false
        val destinationId = heldByToken.remove(token.id) ?: return false
        heldByDest.remove(destinationId)
        generationsByToken.remove(token.id)
        true
    }

    /** Release every reservation held by this session (shutdown / teardown). Idempotent. */
    fun releaseAll() {
        synchronized(lock) {
            heldByToken.clear()
            heldByDest.clear()
            generationsByToken.clear()
        }
    }

    /** Number of reservations currently held. O(1). */
    val heldCount: Int get() = synchronized(lock) { heldByToken.size }

    /** Destination ids currently holding a reservation (sorted, snapshot). */
    fun heldDestinationIds(): List<String> = synchronized(lock) { heldByDest.keys.sorted() }

    /** True when the destination already holds a reservation in this session. */
    fun isHeld(destinationId: String): Boolean = synchronized(lock) { destinationId in heldByDest }

    /** Releases [token] if still held and returns the destination id it held. */
    fun releaseAndReturn(token: Token?): String? = synchronized(lock) {
        if (token == null) return null
        val destinationId = heldByToken.remove(token.id) ?: return null
        heldByDest.remove(destinationId)
        generationsByToken.remove(token.id)
        destinationId
    }

    /** The reservation for a destinations id, if held. For diagnostics only. */
    fun currentToken(destinationId: String): Token? = synchronized(lock) {
        val tid = heldByDest[destinationId] ?: return null
        Token(tid, heldByToken[tid] ?: return null, sessionId, generationsByToken[tid] ?: return null)
    }
}
