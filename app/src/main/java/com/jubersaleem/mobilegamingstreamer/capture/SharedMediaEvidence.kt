package com.jubersaleem.mobilegamingstreamer.capture

/** Conservative policy for the legacy RootEncoder graph.
 *
 * Its GL stage synthesizes/clamps presentation timestamps and its codec rebases
 * them. A timestamp seen at the scene output therefore cannot identify a codec
 * or socket frame. Socket progress remains useful transport evidence, but is not
 * evidence that a particular capture frame reached a destination. This policy
 * must not be relaxed until that graph exposes a generation-fenced correlation.
 */
internal object SharedMediaEvidence {
    /** The legacy library does not expose a generation-fenced frame link. */
    fun recoveryClear(): Boolean = false

    fun present(base: OutputAggregate.OutputStatus,
        localMatch: SharedCodecSocketLineage.Match? = null): OutputAggregate.OutputStatus {
        if (base.state != OutputAggregate.OutputState.LIVE &&
            base.state != OutputAggregate.OutputState.DEGRADED) return base
        val detail = (if (localMatch == null) "Codec-to-socket frame correlation unavailable. "
            else "Encoded frame matched a local destination write. ") +
            "Shared capture-to-socket video correlation unavailable; receiver playback unverified."
        return base.copy(state = OutputAggregate.OutputState.DEGRADED,
            health = if (base.health == StreamHealth.DEGRADED || base.health == StreamHealth.STALLED)
                base.health else StreamHealth.UNKNOWN,
            detail = listOf(base.detail, detail).filter { it.isNotBlank() }.joinToString(" "))
    }

    /** For adaptation only: never turn independent transport pressure into
     * missing pressure. Do not manufacture unknown network slots or erase
     * measured rates. The shared group cannot qualify for an increase based
     * solely on socket/codec progress while media correlation is unavailable. */
    fun constrainIncrease(transport: SharedNetworkHealth.Assessment): SharedNetworkHealth.Assessment =
        transport.copy(healthy = false)
}
