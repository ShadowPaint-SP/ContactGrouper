package de.drvlabs.contactgrouper.groups

import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import de.drvlabs.contactgrouper.groups.GroupMutationResult.Success
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

class GroupViewModel(
    private val repository: GroupsRepository
) : ViewModel() {

    val state: StateFlow<GroupsListState> = repository.observeGroups()
        .map(::GroupsListState)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            GroupsListState()
        )

    val pendingDeviceSyncRingtoneConfirmation =
        repository.pendingDeviceSyncRingtoneConfirmation

    private val mutableMessages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val messages = mutableMessages.asSharedFlow()

    private val undoEvents = Channel<MembershipDelta>(Channel.CONFLATED)
    val undoRequests = undoEvents.receiveAsFlow()

    suspend fun editGroup(groupId: Int, name: String, color: Color) =
        repository.editGroup(groupId, name, color)

    suspend fun changeMemberships(edit: MembershipEdit.Bulk): GroupMutationResult = viewModelScope.async {
        val outcome = repository.changeMemberships(edit)
        handleResult(outcome.result)
        outcome.undo?.let { undoEvents.send(it) }
        if (outcome.undo != null) Success else outcome.result
    }.await()

    fun undo(delta: MembershipDelta) {
        viewModelScope.launch { handleResult(repository.undoMemberships(delta)) }
    }

    suspend fun setContactGroups(contactId: Long, groupIds: List<Int>): GroupMutationResult {
        val edit = MembershipEdit.Replace(contactId, groupIds.toSet())
        return handleResult(repository.changeMemberships(edit).result)
    }

    suspend fun removeContactFromGroup(
        groupId: Int,
        contactId: Long
    ): GroupMutationResult {
        return handleResult(repository.removeContactFromGroup(groupId, contactId))
    }

    suspend fun changeGroupRingtone(
        groupId: Int,
        ringtoneUri: Uri?
    ): GroupMutationResult {
        return handleResult(repository.changeGroupRingtone(groupId, ringtoneUri))
    }

    suspend fun deleteGroup(groupId: Int): GroupMutationResult {
        return handleResult(repository.deleteGroup(groupId))
    }

    suspend fun deleteGroups(groupIds: List<Int>): GroupMutationResult {
        return handleResult(
            deleteGroupsSequentially(groupIds) { groupId ->
                repository.deleteGroup(groupId)
            }
        )
    }

    suspend fun acceptPendingDeviceSyncRingtoneChanges(shown: DeviceSyncRingtoneConfirmation): GroupMutationResult {
        return handleResult(repository.acceptPendingDeviceSyncRingtoneChanges(shown))
    }

    fun cancelPendingDeviceSyncRingtoneChanges(shown: DeviceSyncRingtoneConfirmation) {
        repository.cancelPendingDeviceSyncRingtoneChanges(shown)
    }

    companion object {
        fun factory(repository: GroupsRepository): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return GroupViewModel(repository) as T
                }
            }
        }
    }

    private suspend fun handleResult(result: GroupMutationResult): GroupMutationResult {
        if (result != Success) {
            result.userMessageResId()?.let { messageResId ->
                mutableMessages.emit(messageResId)
            }
        }
        return result
    }
}

internal suspend fun deleteGroupsSequentially(
    groupIds: List<Int>,
    deleteGroup: suspend (Int) -> GroupMutationResult
): GroupMutationResult {
    groupIds.forEach { groupId ->
        val result = deleteGroup(groupId)
        if (result != Success) {
            return result
        }
    }
    return Success
}
