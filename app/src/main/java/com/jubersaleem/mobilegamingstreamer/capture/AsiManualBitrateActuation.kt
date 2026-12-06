package com.jubersaleem.mobilegamingstreamer.capture

/** Runs an already grouped manual bitrate request once per codec. A successful
 * call means only that the setter returned; it is not a bitrate measurement.
 * The owner must use session-specific group identities and invoke this on its
 * control thread. Independent group failures cannot prevent sibling commands.
 */
internal object AsiManualBitrateActuation {
    data class Group(val request: AsiCoordinator.ManualBitrateRequest, val activeMembers: List<String>)
    data class Result(val submittedGroups: Map<String, Int>, val submittedMembers: Map<String, Int>)

    fun apply(now: Long, asi: AsiCoordinator, groups: List<Group>, clock: () -> Long = { now },
        validate: (String, Int) -> Boolean = { _, _ -> true }, retune: (String, Int) -> Boolean): Result {
        require(groups.map { it.request.groupId }.distinct().size == groups.size)
        val plan = asi.requestManualBitrates(now, groups.map { it.request })
        val submittedGroups = linkedMapOf<String, Int>()
        val submittedMembers = linkedMapOf<String, Int>()
        for (group in groups) {
            val id = group.request.groupId
            val decision = plan.manualBitrates[id] ?: continue
            val command = decision.commandedBps ?: continue
            val commandId = decision.commandId ?: continue
            val succeeded = asi.executeBitrate(clock(), id, commandId, clock = clock,
                validate = { validate(id, command) }) { target -> retune(id, target) }
            if (succeeded) {
                submittedGroups[id] = command
                group.activeMembers.forEach { submittedMembers[it] = command }
            }
        }
        return Result(submittedGroups, submittedMembers)
    }
}
