package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/** Complete immutable encode+picture compatibility; no URLs or connection state in keys.
 * Deliberately conservative: a named codec and automatic codec selection do not merge.
 */
internal object EncoderGroupPlan {
    data class Member(val id: String, val profile: DestinationProfile, val iframeSeconds: Int)
    data class Key(val profile: DestinationProfile, val iframeSeconds: Int)
    fun key(member: Member) = Key(member.profile.copy(
        fps = DestinationProfileRules.snapFps(member.profile.fps),
        videoBitrateKbps = member.profile.effectiveVideoBitrateKbps()), EncoderConfig.iframeOrDefault(member.iframeSeconds))
    fun groups(members: List<Member>): List<List<Member>> {
        require(members.map { it.id }.distinct().size == members.size)
        return members.groupBy(::key).values.toList()
    }
}
