package com.jubersaleem.mobilegamingstreamer.capture

/** Runs an already grouped manual bitrate request once per codec. A successful
 * call means only that the setter returned; it is not a bitrate measurement.
 * The owner must use session-specific group identities and invoke this on its
 * control thread. Independent group failures cannot prevent sibling commands.
 */
internal object AsiManualBitrateActuation {
    data class Group(val request: AsiCoordinator.ManualBitrateRequest, val activeMembers: List<String>)
    data class Result(val submittedGroups: Map<String, Int>, val submittedMembers: Map<String, Int>)

    fun apply(now: Long, asi: AsiCoordinator, groups: List<Group>, retune: (String, Int) -> Boolean): Result {
        require(groups.map { it.request.groupId }.distinct().size == groups.size)
        val plan = asi.requestManualBitrates(now, groups.map { it.request })
        val submittedGroups = linkedMapOf<String, Int>()
        val submittedMembers = linkedMapOf<String, Int>()
        for (group in groups) {
            val id = group.request.groupId
            val command = plan.manualBitrates[id]?.commandedBps ?: continue
            val succeeded = try { retune(id, command) } catch (_: Exception) { false }
            asi.recordManualBitrateResult(now, id, command, succeeded)
            if (succeeded) {
                submittedGroups[id] = command
                group.activeMembers.forEach { submittedMembers[it] = command }
            }
        }
        return Result(submittedGroups, submittedMembers)
    }
}
