package com.jubersaleem.mobilegamingstreamer.capture

/** Evaluate every current destination that depends on an encoder. The caller
 * obtains member identities from the real engine and each member's correlated
 * media assessment. A topology or transport-generation change during sampling
 * invalidates the result. No locks are held across destination observations. */
internal object EncoderGroupMediaAssessment {
    fun <Owner : Any> ready(members: () -> List<EncoderGroupMembershipFence.Member<Owner>>?,
        mediaReady: (EncoderGroupMembershipFence.Member<Owner>) -> Boolean): Boolean {
        val before = members() ?: return false
        if (before.isEmpty() || before.any { !mediaReady(it) }) return false
        return EncoderGroupMembershipFence.current(before, members())
    }
}
