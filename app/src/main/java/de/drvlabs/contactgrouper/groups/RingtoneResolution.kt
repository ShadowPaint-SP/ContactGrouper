package de.drvlabs.contactgrouper.groups

data class EffectiveGroupMembership(
    val group: Group,
    val membership: GroupMembership
)

object RingtoneResolution {

    fun resolvePrimaryMembershipId(memberships: List<GroupMembership>): Int? {
        return memberships.maxByOrNull { it.assignedAt }
            ?.groupId
    }

    fun resolveWinningMembershipId(
        memberships: List<GroupMembership>,
        hasRingtone: (groupId: Int) -> Boolean
    ): Int? {
        return newestEligible(memberships, hasRingtone)?.groupId
    }

    private fun newestEligible(
        memberships: List<GroupMembership>,
        hasRingtone: (Int) -> Boolean
    ): GroupMembership? = memberships.asSequence()
        .filter { hasRingtone(it.groupId) }
        .maxByOrNull(GroupMembership::assignedAt)

    fun resolveWinningMembership(
        groupsById: Map<Int, Group>,
        memberships: List<GroupMembership>
    ): EffectiveGroupMembership? {
        val winner = newestEligible(memberships) { groupsById[it]?.ringtoneUri != null }
            ?: return null
        val winnerGroup = groupsById[winner.groupId] ?: return null
        return EffectiveGroupMembership(
            group = winnerGroup,
            membership = winner
        )
    }
}
