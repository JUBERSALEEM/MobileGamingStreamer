package com.jubersaleem.mobilegamingstreamer.capture

/** Point-in-time identities of all active destinations depending on one codec.
 * Sender generations are local to their output; owner identity is also required.
 * This does not lock lifecycles or prove that a command was applied. */
internal object EncoderGroupMembershipFence {
    data class Member<Owner : Any>(val id: String, val owner: Owner, val generation: Long)

    fun <Owner : Any> current(before: List<Member<Owner>>?, after: List<Member<Owner>>?): Boolean {
        if (before.isNullOrEmpty() || after == null || before.size != after.size ||
            before.any { it.id.isBlank() || it.generation <= 0 } ||
            before.map { it.id }.toSet().size != before.size ||
            after.map { it.id }.toSet().size != after.size) return false
        val byId = after.associateBy { it.id }
        return before.all { old ->
            val fresh = byId[old.id]
            fresh != null && fresh.owner === old.owner && fresh.generation == old.generation
        }
    }
}
