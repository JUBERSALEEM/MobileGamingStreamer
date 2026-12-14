package com.pedro.rtmp.rtmp

/** Packetizer revision ledger for the bounded shared sender queue. Video PTS must
 * be strictly increasing at admission (the direct pipeline enforces this).
 * Missing/evicted entries fail closed. Audio is never registered or discarded here.
 *
 * Publication permits cover packetization AND socket writes. Replacement pauses
 * new permits and succeeds only if all existing permits have returned. No lock
 * is held during packetization or socket I/O; callers must not wait under a lock. */
internal class SenderVideoOwnership<P : Any> {
  internal data class Claim<P>(val revision: Long, val packetizer: P)
  private var revision = 0L
  private var packetizer: P? = null
  private var paused = false
  private var inFlight = 0
  // Do not permit a later frame to claim an older queued frame's ledger slot,
  // even if the previous slot was evicted or a packetizer was reinstalled.
  private var lastAdmittedPts: Long? = null
  private val pending = LinkedHashMap<Long, Claim<P>>()

  @Synchronized fun install(value: P) {
    revision++
    packetizer = value
    pending.clear()
  }

  @Synchronized fun invalidate() {
    revision++
    packetizer = null
    pending.clear()
  }

  /** Register before queue submission. Overflow or an untracked frame fails closed. */
  @Synchronized fun register(ptsUs: Long, capacity: Int): Boolean {
    val current = packetizer ?: return false
    if (paused || capacity <= 0 || lastAdmittedPts?.let { ptsUs <= it } == true) return false
    while (pending.size >= capacity) pending.remove(pending.keys.first())
    pending[ptsUs] = Claim(revision, current)
    lastAdmittedPts = ptsUs
    return true
  }

  @Synchronized fun claim(ptsUs: Long): Claim<P>? = pending.remove(ptsUs)?.takeIf {
    it.revision == revision && it.packetizer === packetizer
  }

  @Synchronized fun current(claim: Claim<P>): Boolean =
    claim.revision == revision && claim.packetizer === packetizer

  /** A permit represents one complete packetization and all its socket writes. */
  @Synchronized fun beginPublication(claim: Claim<P>): Boolean {
    if (paused || !current(claim)) return false
    inFlight++
    return true
  }

  @Synchronized fun endPublication() {
    check(inFlight > 0)
    inFlight--
  }

  /** Pause is non-blocking. A caller must pause ALL members before testing idle. */
  @Synchronized fun pause() { paused = true }
  @Synchronized fun isIdle(): Boolean = inFlight == 0
  @Synchronized fun resume() { paused = false }

  /** Only a paused, idle sender may be fenced for a codec replacement. */
  @Synchronized fun invalidatePaused() {
    check(paused && inFlight == 0)
    revision++
    packetizer = null
    pending.clear()
  }
}
