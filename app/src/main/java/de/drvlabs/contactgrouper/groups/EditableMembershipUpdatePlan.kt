package de.drvlabs.contactgrouper.groups

data class EditableMembershipUpdatePlan(
    val groupIdsToAdd: List<Int>,
    val membershipsToRemove: List<GroupMembership>
)

fun planEditableMembershipUpdate(
    currentMemberships: List<GroupMembership>,
    groupsById: Map<Int, Group>,
    selectedGroupIds: Set<Int>
): EditableMembershipUpdatePlan {
    val editableMemberships = currentMemberships.filter { membership ->
        groupsById[membership.groupId]?.isMembershipEditable == true
    }
    val existingEditableGroupIds = editableMemberships.map(GroupMembership::groupId).toSet()
    val selectedEditableGroupIds = selectedGroupIds.filterTo(linkedSetOf()) { groupId ->
        groupsById[groupId]?.isMembershipEditable == true
    }

    val groupIdsToAdd = groupsById.values
        .asSequence()
        .filter { it.id in selectedEditableGroupIds && it.id !in existingEditableGroupIds }
        .sortedBy { it.name.lowercase() }
        .map(Group::id)
        .toList()
    val membershipsToRemove = editableMemberships.filter { it.groupId !in selectedEditableGroupIds }

    return EditableMembershipUpdatePlan(
        groupIdsToAdd = groupIdsToAdd,
        membershipsToRemove = membershipsToRemove
    )
}

sealed interface MembershipEdit {
    val contacts: Set<Long>

    data class Bulk(override val contacts: Set<Long>, val changes: Map<Int, Boolean>) : MembershipEdit
    data class Replace(val contactId: Long, val selected: Set<Int>) : MembershipEdit {
        override val contacts = setOf(contactId)
    }
}

data class MembershipResult(val result: GroupMutationResult, val undo: MembershipDelta?)

data class MembershipDelta(val added: List<GroupMembership>, val removed: List<GroupMembership>) {
    val contacts = (added + removed).mapTo(mutableSetOf(), GroupMembership::contactId)

    // Avoid undoing a later edit to the same membership. Unrelated edits are safe.
    fun inverseIfCurrent(rows: List<GroupMembership>): MembershipDelta? {
        val current = rows.associateBy { it.contactId to it.groupId }
        if (added.any { current[it.contactId to it.groupId] != it } ||
            removed.any { current.containsKey(it.contactId to it.groupId) }
        ) return null
        return MembershipDelta(removed, added)
    }
}

internal fun MembershipEdit.plan(
    rows: List<GroupMembership>,
    groups: Map<Int, Group>,
    now: Long
): MembershipDelta {
    val byContact = rows.groupBy(GroupMembership::contactId)
    val added = mutableListOf<GroupMembership>()
    val removed = mutableListOf<GroupMembership>()
    val targets = if (this is MembershipEdit.Bulk) groups.filterKeys { it in changes } else groups
    val selected = when (this) {
        is MembershipEdit.Replace -> selected
        is MembershipEdit.Bulk -> changes.filterValues { it }.keys
    }
    for (id in contacts) {
        val existing = byContact[id].orEmpty()
        val plan = planEditableMembershipUpdate(existing, targets, selected)
        var time = maxOf(now, (existing.maxOfOrNull { it.assignedAt } ?: 0L) + 1)
        for (groupId in plan.groupIdsToAdd) {
            added += GroupMembership(groupId, id, time++, groups.getValue(groupId).syncSource)
        }
        removed += plan.membershipsToRemove
    }
    return MembershipDelta(added, removed)
}
