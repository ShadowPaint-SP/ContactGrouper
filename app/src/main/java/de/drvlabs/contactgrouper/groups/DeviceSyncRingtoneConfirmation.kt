package de.drvlabs.contactgrouper.groups

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DeviceSyncRingtoneMode {
    ApplyImmediately,
    RequireConfirmation
}

// Each preview is a separate approval, even when two syncs involve the same IDs.
class DeviceSyncRingtoneConfirmation(
    val contactIds: Set<Long>,
    val groupIds: Set<Int>
) {
    val ringtoneCount: Int
        get() = contactIds.size

    val contactCount: Int
        get() = contactIds.size

    val groupCount: Int
        get() = groupIds.size
}

internal object DeviceSyncRingtonePreview {
    suspend fun calculate(
        contactIds: Set<Long>,
        membershipsByContact: Map<Long, List<GroupMembership>>,
        groupsById: Map<Int, Group>,
        existingStatesByContact: Map<Long, ContactRingtoneState>,
        existingContactIds: suspend (Set<Long>) -> Set<Long>,
        ringtoneUriForGroup: (Group) -> String? = { group -> group.ringtoneUri?.toString() }
    ): DeviceSyncRingtoneConfirmation? {
        val pendingGroups = mutableMapOf<Long, Int>()

        contactIds.forEach { contactId ->
            val memberships = membershipsByContact[contactId].orEmpty()
            val existingState = existingStatesByContact[contactId]
            val winnerGroupId = RingtoneResolution.resolveWinningMembershipId(memberships) { groupId ->
                groupsById[groupId]?.let(ringtoneUriForGroup) != null
            }
            val winnerGroup = winnerGroupId?.let(groupsById::get)

            if (winnerGroup == null) {
                val previousGroupId = existingState?.lastAppliedGroupId ?: return@forEach
                pendingGroups[contactId] = previousGroupId
                return@forEach
            }

            val winnerRingtoneUri = ringtoneUriForGroup(winnerGroup)
            val needsUpdate =
                existingState?.lastAppliedGroupId != winnerGroup.id ||
                    existingState.lastAppliedRingtoneUri != winnerRingtoneUri
            if (needsUpdate) {
                pendingGroups[contactId] = winnerGroup.id
            }
        }

        if (pendingGroups.isEmpty()) return null

        // An applied ringtone can outlive a deleted or merged Android contact.
        // Keep the original ringtone in case the contact is only temporarily unavailable.
        val available = existingContactIds(pendingGroups.keys)
        if (available.isEmpty()) return null
        return DeviceSyncRingtoneConfirmation(
            contactIds = available,
            groupIds = available.mapTo(mutableSetOf(), pendingGroups::getValue)
        )
    }
}

internal class DeviceSyncRingtoneConfirmationController(
    private val loadPendingPreview: suspend () -> DeviceSyncRingtoneConfirmation?,
    private val applyRingtoneChanges: suspend (Set<Long>) -> Boolean
) {
    private val mutablePendingConfirmation =
        MutableStateFlow<DeviceSyncRingtoneConfirmation?>(null)
    val pendingConfirmation: StateFlow<DeviceSyncRingtoneConfirmation?> =
        mutablePendingConfirmation.asStateFlow()

    suspend fun handleDeviceSync(mode: DeviceSyncRingtoneMode): GroupMutationResult {
        val preview = loadPendingPreview()
        return when (mode) {
            DeviceSyncRingtoneMode.RequireConfirmation -> {
                mutablePendingConfirmation.value = preview
                GroupMutationResult.Success
            }
            DeviceSyncRingtoneMode.ApplyImmediately -> {
                mutablePendingConfirmation.value = null
                if (preview == null) GroupMutationResult.Success else apply(preview)
            }
        }
    }

    suspend fun acceptPending(shown: DeviceSyncRingtoneConfirmation): GroupMutationResult {
        if (!mutablePendingConfirmation.compareAndSet(shown, null)) return GroupMutationResult.Success
        return apply(shown)
    }

    private suspend fun apply(preview: DeviceSyncRingtoneConfirmation): GroupMutationResult {
        return if (applyRingtoneChanges(preview.contactIds)) {
            GroupMutationResult.Success
        } else {
            GroupMutationResult.ProviderWriteFailed(GroupMutationAction.SYNC_RINGTONES)
        }
    }

    fun cancelPending(shown: DeviceSyncRingtoneConfirmation) {
        mutablePendingConfirmation.compareAndSet(shown, null)
    }
}
