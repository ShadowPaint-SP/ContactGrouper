package de.drvlabs.contactgrouper.groups

import androidx.annotation.StringRes
import de.drvlabs.contactgrouper.R

enum class GroupMutationAction {
    CREATE_GROUP,
    EDIT_GROUP,
    SET_CONTACT_GROUPS,
    REMOVE_MEMBERSHIP,
    CHANGE_RINGTONE,
    DELETE_GROUP,
    SYNC_DEVICE_GROUPS,
    SYNC_RINGTONES
}

sealed interface GroupMutationResult {
    data object Success : GroupMutationResult
    data class ProviderWriteFailed(
        val action: GroupMutationAction
    ) : GroupMutationResult
    data object PermissionDenied : GroupMutationResult
    data object DuplicateName : GroupMutationResult
    data object Conflict : GroupMutationResult
    data object InvalidRequest : GroupMutationResult
    data object ReservedSystemGroupName : GroupMutationResult
}

val GroupMutationResult.isSuccess: Boolean
    get() = this is GroupMutationResult.Success

@StringRes
fun GroupMutationResult.userMessageResId(): Int? {
    return when (this) {
        GroupMutationResult.Success -> null
        GroupMutationResult.PermissionDenied -> R.string.mutation_permission_denied

        GroupMutationResult.DuplicateName -> R.string.duplicate_name
        GroupMutationResult.Conflict -> R.string.mutation_conflict

        GroupMutationResult.InvalidRequest -> R.string.mutation_invalid_request

        GroupMutationResult.ReservedSystemGroupName -> R.string.mutation_reserved_system_group_name

        is GroupMutationResult.ProviderWriteFailed -> when (action) {
            GroupMutationAction.EDIT_GROUP -> R.string.rename_failed
            GroupMutationAction.CREATE_GROUP -> R.string.mutation_create_group_provider_failed

            GroupMutationAction.SET_CONTACT_GROUPS -> R.string.mutation_set_contact_groups_provider_failed

            GroupMutationAction.REMOVE_MEMBERSHIP -> R.string.mutation_remove_membership_provider_failed

            GroupMutationAction.CHANGE_RINGTONE -> R.string.mutation_change_ringtone_provider_failed

            GroupMutationAction.DELETE_GROUP -> R.string.mutation_delete_group_provider_failed

            GroupMutationAction.SYNC_RINGTONES -> R.string.mutation_sync_ringtones_failed

            GroupMutationAction.SYNC_DEVICE_GROUPS -> R.string.mutation_sync_device_groups_provider_failed
        }
    }
}
