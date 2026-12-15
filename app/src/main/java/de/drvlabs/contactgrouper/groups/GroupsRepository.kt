package de.drvlabs.contactgrouper.groups

import android.net.Uri
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface GroupsRepository {
    val pendingDeviceSyncRingtoneConfirmation: StateFlow<DeviceSyncRingtoneConfirmation?>

    fun observeGroups(): Flow<List<Group>>
    fun observeMemberships(): Flow<List<GroupMembership>>
    suspend fun getGroup(groupId: Int): Group?
    suspend fun createLocalGroup(name: String, ringtoneUri: Uri?, color: Color = defaultGroupColor): GroupMutationResult
    suspend fun editGroup(groupId: Int, name: String, color: Color): GroupMutationResult
    suspend fun changeMemberships(edit: MembershipEdit): MembershipResult
    suspend fun undoMemberships(delta: MembershipDelta): GroupMutationResult
    suspend fun removeContactFromGroup(groupId: Int, contactId: Long): GroupMutationResult
    suspend fun changeGroupRingtone(groupId: Int, ringtoneUri: Uri?): GroupMutationResult
    suspend fun deleteGroup(groupId: Int): GroupMutationResult
    suspend fun syncDeviceGroups(
        source: DeviceGroupSource,
        ringtoneMode: () -> DeviceSyncRingtoneMode
    ): GroupMutationResult
    suspend fun acceptPendingDeviceSyncRingtoneChanges(shown: DeviceSyncRingtoneConfirmation): GroupMutationResult
    fun cancelPendingDeviceSyncRingtoneChanges(shown: DeviceSyncRingtoneConfirmation)
}
