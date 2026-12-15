package de.drvlabs.contactgrouper.groups

import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.room.withTransaction
import de.drvlabs.contactgrouper.AppError
import de.drvlabs.contactgrouper.AppErrorOrigin
import de.drvlabs.contactgrouper.AppErrorReporter
import de.drvlabs.contactgrouper.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RoomGroupsRepository(
    private val database: GroupDatabase,
    private val ringtoneGateway: ContactRingtoneGateway,
    private val deviceGroupWriteGateway: DeviceGroupWriteGateway,
    private val appErrorReporter: AppErrorReporter = AppErrorReporter(),
    private val getString: (Int) -> String = { "" },
    private val clock: () -> Long = { System.currentTimeMillis() }
) : GroupsRepository {

    private val deviceSyncRingtoneConfirmationController =
        DeviceSyncRingtoneConfirmationController(
            loadPendingPreview = ::loadPendingDeviceSyncRingtoneConfirmation,
            applyRingtoneChanges = ::refreshRingtones
        )

    private data class MirrorOutcome(
        val group: Group,
        val mirroredToDevice: Boolean,
        val additionalAffectedContactIds: Set<Long> = emptySet()
    )

    override val pendingDeviceSyncRingtoneConfirmation =
        deviceSyncRingtoneConfirmationController.pendingConfirmation

    override fun observeGroups(): Flow<List<Group>> = database.groupDao.getAllGroups()

    override fun observeMemberships(): Flow<List<GroupMembership>> =
        database.membershipDao.observeAllMemberships()

    override suspend fun getGroup(groupId: Int): Group? = database.groupDao.getGroupById(groupId)

    override suspend fun createLocalGroup(name: String, ringtoneUri: Uri?, color: Color): GroupMutationResult {
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) {
            return GroupMutationResult.InvalidRequest
        }
        if (isReservedSystemGroupName(trimmedName)) {
            return GroupMutationResult.ReservedSystemGroupName
        }

        return runMutation {
            if (database.groupDao.getAllGroups().first().any { it.name.equals(trimmedName, true) }) {
                return@runMutation GroupMutationResult.DuplicateName
            }
            database.groupDao.insertGroup(
                Group(
                    name = trimmedName,
                    ringtoneUri = ringtoneUri,
                    color = color,
                    syncSource = GroupSyncSource.LOCAL
                )
            )
            GroupMutationResult.Success
        }
    }

    private val mutationLock = Mutex()

    override suspend fun editGroup(groupId: Int, name: String, color: Color): GroupMutationResult =
        runMutation(GroupMutationAction.EDIT_GROUP) {
            val group = database.groupDao.getGroupById(groupId) ?: return@runMutation GroupMutationResult.Conflict
            val title = name.trim()
            if (title != group.name) {
                if (title.isEmpty() || group.isReadOnly) return@runMutation GroupMutationResult.InvalidRequest
                if (isReservedSystemGroupName(title)) return@runMutation GroupMutationResult.ReservedSystemGroupName
                if (database.groupDao.getAllGroups().first().any { it.id != groupId && it.name.equals(title, true) }) {
                    return@runMutation GroupMutationResult.DuplicateName
                }
                if (group.deviceGroupId != null &&
                    !deviceGroupWriteGateway.renameGroup(group.deviceGroupId, group.name, title)
                ) return@runMutation GroupMutationResult.ProviderWriteFailed(GroupMutationAction.EDIT_GROUP)
            }
            database.groupDao.updateGroup(group.copy(name = title, color = color))
            GroupMutationResult.Success
        }

    private suspend fun memberships(ids: Set<Long>) =
        ids.queryInBatches(database.membershipDao::getMembershipsForContacts)

    private suspend fun groups(ids: Set<Int>) =
        ids.queryInBatches(database.groupDao::getGroupsByIds).associateBy(Group::id)

    override suspend fun changeMemberships(edit: MembershipEdit): MembershipResult {
        var undo: MembershipDelta? = null
        val result = runMutation(GroupMutationAction.SET_CONTACT_GROUPS) {
            val rows = memberships(edit.contacts)
            val ids = when (edit) {
                is MembershipEdit.Bulk -> edit.changes.keys
                is MembershipEdit.Replace -> edit.selected + rows.map(GroupMembership::groupId)
            }
            val targets = groups(ids)
            if (edit is MembershipEdit.Bulk && ids.any { targets[it]?.isMembershipEditable != true }) {
                return@runMutation GroupMutationResult.Conflict
            }
            val cache = ContactAccountLookupCache()
            val plan = edit.plan(rows, targets, clock())
            val mirrors = plan.added.groupBy(GroupMembership::groupId).mapValues { (id, additions) ->
                ensureMirrorForLocalGroup(targets.getValue(id), additions.map(GroupMembership::contactId), cache)
            }
            // Mirroring may merge a local group into an existing device group.
            val resolved = targets.map { (id, group) -> mirrors[id]?.group ?: group }.associateBy(Group::id)
            val delta = if (mirrors.any { (id, mirror) -> id != mirror.group.id }) {
                val selected = plan.added.map { mirrors.getValue(it.groupId).group.id }.toSet()
                val updated = when (edit) {
                    is MembershipEdit.Replace -> edit.copy(selected = edit.selected + selected)
                    is MembershipEdit.Bulk -> edit.copy(changes = edit.changes + selected.associateWith { true })
                }
                updated.plan(memberships(edit.contacts), resolved, clock())
            } else plan
            val extra = mirrors.values.flatMap { it.additionalAffectedContactIds }.toSet()
            val synced = applyMemberships(delta, resolved, cache, extra) { undo = delta }
            if (synced && mirrors.values.all { it.mirroredToDevice }) GroupMutationResult.Success
            else GroupMutationResult.ProviderWriteFailed(GroupMutationAction.SET_CONTACT_GROUPS)
        }
        return MembershipResult(result, undo)
    }

    override suspend fun undoMemberships(delta: MembershipDelta): GroupMutationResult =
        runMutation(GroupMutationAction.SET_CONTACT_GROUPS) {
            val inverse = delta.inverseIfCurrent(memberships(delta.contacts))
                ?: return@runMutation GroupMutationResult.Conflict
            val ids = (delta.added + delta.removed).map { it.groupId }.toSet()
            val targets = groups(ids)
            if (ids.any { targets[it]?.isMembershipEditable != true }) return@runMutation GroupMutationResult.Conflict
            if (applyMemberships(inverse, targets, ContactAccountLookupCache())) GroupMutationResult.Success
            else GroupMutationResult.ProviderWriteFailed(GroupMutationAction.SET_CONTACT_GROUPS)
        }

    private suspend fun applyMemberships(
        delta: MembershipDelta,
        groups: Map<Int, Group>,
        cache: ContactAccountLookupCache,
        extra: Set<Long> = emptySet(),
        onCommitted: () -> Unit = {}
    ): Boolean {
        if (delta.contacts.isNotEmpty()) {
            database.withTransaction {
                database.membershipDao.upsertMemberships(delta.added)
                for (row in delta.removed) database.membershipDao.deleteMembership(row.groupId, row.contactId)
            }
            onCommitted()
        }
        var synced = true
        for (row in delta.added) {
            val group = groups.getValue(row.groupId)
            if (group.deviceGroupId != null &&
                !deviceGroupWriteGateway.addContactToGroup(row.contactId, group, cache)
            ) synced = false
        }
        for (row in delta.removed) {
            val deviceId = groups.getValue(row.groupId).deviceGroupId ?: continue
            if (!deviceGroupWriteGateway.removeContactFromGroup(row.contactId, deviceId)) synced = false
        }
        return refreshRingtones(delta.contacts + extra) && synced
    }

    override suspend fun removeContactFromGroup(
        groupId: Int,
        contactId: Long
    ): GroupMutationResult {
        return runMutation(GroupMutationAction.REMOVE_MEMBERSHIP) {
            val group = database.groupDao.getGroupById(groupId) ?: return@runMutation GroupMutationResult.InvalidRequest
            if (!group.isMembershipEditable) {
                return@runMutation GroupMutationResult.Conflict
            }

            database.membershipDao.deleteMembership(groupId, contactId)
            var providerWriteFailed = false
            group.deviceGroupId?.let { deviceGroupId ->
                if (!deviceGroupWriteGateway.removeContactFromGroup(contactId, deviceGroupId)) {
                    providerWriteFailed = true
                }
            }
            if (!refreshRingtones(setOf(contactId))) {
                providerWriteFailed = true
            }

            if (providerWriteFailed) {
                GroupMutationResult.ProviderWriteFailed(GroupMutationAction.REMOVE_MEMBERSHIP)
            } else {
                GroupMutationResult.Success
            }
        }
    }

    override suspend fun changeGroupRingtone(
        groupId: Int,
        ringtoneUri: Uri?
    ): GroupMutationResult {
        return runMutation(GroupMutationAction.CHANGE_RINGTONE) {
            val group = database.groupDao.getGroupById(groupId) ?: return@runMutation GroupMutationResult.InvalidRequest
            database.groupDao.updateGroup(group.copy(ringtoneUri = ringtoneUri))

            val affectedContacts = database.membershipDao
                .getMembershipsForGroup(groupId)
                .map { it.contactId }
                .toSet()

            if (refreshRingtones(affectedContacts)) {
                GroupMutationResult.Success
            } else {
                GroupMutationResult.ProviderWriteFailed(GroupMutationAction.CHANGE_RINGTONE)
            }
        }
    }

    override suspend fun deleteGroup(groupId: Int): GroupMutationResult {
        return runMutation(GroupMutationAction.DELETE_GROUP) {
            val group = database.groupDao.getGroupById(groupId) ?: return@runMutation GroupMutationResult.InvalidRequest
            if (!group.canDelete) {
                return@runMutation GroupMutationResult.Conflict
            }

            group.deviceGroupId?.let { deviceGroupId ->
                if (!deviceGroupWriteGateway.deleteGroup(deviceGroupId)) {
                    return@runMutation GroupMutationResult.ProviderWriteFailed(
                        GroupMutationAction.DELETE_GROUP
                    )
                }
            }

            val affectedContacts = database.membershipDao
                .getMembershipsForGroup(groupId)
                .map { it.contactId }
                .toSet()

            database.groupDao.deleteGroup(group)

            if (refreshRingtones(affectedContacts)) {
                GroupMutationResult.Success
            } else {
                GroupMutationResult.ProviderWriteFailed(GroupMutationAction.DELETE_GROUP)
            }
        }
    }

    override suspend fun syncDeviceGroups(
        source: DeviceGroupSource,
        ringtoneMode: () -> DeviceSyncRingtoneMode
    ): GroupMutationResult {
        // Reading before a pending edit commits can replay stale memberships or group names.
        return mutationLock.withLock {
            val snapshot = source.loadSnapshot()
            applyDeviceSnapshot(snapshot.withoutReservedSystemGroups(), ringtoneMode)
        }
    }

    private suspend fun applyDeviceSnapshot(
        importableSnapshot: DeviceGroupSnapshot,
        ringtoneMode: () -> DeviceSyncRingtoneMode
    ): GroupMutationResult {
        return handleMutationErrors(GroupMutationAction.SYNC_DEVICE_GROUPS) {
            database.withTransaction {
                val groupDao = database.groupDao
                val membershipDao = database.membershipDao
                val mirroredLocalDeviceGroupIds = groupDao
                    .getGroupsBySource(GroupSyncSource.LOCAL)
                    .mapNotNull { it.deviceGroupId }
                    .toSet()
                val importableSnapshotGroups = importableSnapshot.groups
                    .filter { it.deviceGroupId !in mirroredLocalDeviceGroupIds }
                val importableSnapshotMemberships = importableSnapshot.memberships
                    .filter { it.deviceGroupId !in mirroredLocalDeviceGroupIds }
                val existingDeviceGroups = groupDao.getGroupsBySource(GroupSyncSource.DEVICE)
                val existingDeviceGroupsByDeviceId =
                    existingDeviceGroups.associateBy { it.deviceGroupId }

                val upsertedGroupsByDeviceId = mutableMapOf<Long, Group>()
                importableSnapshotGroups.forEach { deviceGroup ->
                    val existingGroup = existingDeviceGroupsByDeviceId[deviceGroup.deviceGroupId]
                    if (existingGroup == null) {
                        val insertedId = groupDao.insertGroup(
                            Group(
                                name = deviceGroup.title,
                                color = colorForDeviceGroup(deviceGroup.deviceGroupId),
                                syncSource = GroupSyncSource.DEVICE,
                                deviceGroupId = deviceGroup.deviceGroupId,
                                accountName = deviceGroup.accountName,
                                accountType = deviceGroup.accountType,
                                dataSet = deviceGroup.dataSet,
                                isReadOnly = deviceGroup.isReadOnly,
                                isVisible = deviceGroup.isVisible
                            )
                        ).toInt()
                        val insertedGroup = groupDao.getGroupById(insertedId)
                            ?: groupDao.getGroupByDeviceGroupId(deviceGroup.deviceGroupId)
                            ?: throw IllegalStateException(
                                "Inserted device group ${deviceGroup.deviceGroupId} could not be reloaded"
                            )
                        upsertedGroupsByDeviceId[deviceGroup.deviceGroupId] = insertedGroup
                    } else {
                        val updatedGroup = existingGroup.copy(
                            name = deviceGroup.title,
                            syncSource = GroupSyncSource.DEVICE,
                            deviceGroupId = deviceGroup.deviceGroupId,
                            accountName = deviceGroup.accountName,
                            accountType = deviceGroup.accountType,
                            dataSet = deviceGroup.dataSet,
                            isReadOnly = deviceGroup.isReadOnly,
                            isVisible = deviceGroup.isVisible
                        )
                        if (updatedGroup != existingGroup) {
                            groupDao.updateGroup(updatedGroup)
                        }
                        upsertedGroupsByDeviceId[deviceGroup.deviceGroupId] = updatedGroup
                    }
                }

                val snapshotDeviceIds = importableSnapshotGroups.map { it.deviceGroupId }.toSet()
                existingDeviceGroups
                    .filter { it.deviceGroupId !in snapshotDeviceIds }
                    .forEach { staleGroup ->
                        groupDao.deleteGroup(staleGroup)
                    }

                val existingDeviceMemberships =
                    membershipDao.getMembershipsBySource(GroupSyncSource.DEVICE)
                val existingDeviceMembershipKeys =
                    existingDeviceMemberships.map { it.groupId to it.contactId }.toSet()
                val incomingMemberships = importableSnapshotMemberships.mapNotNull { membership ->
                    val group =
                        upsertedGroupsByDeviceId[membership.deviceGroupId] ?: return@mapNotNull null
                    group.id to membership.contactId
                }.toSet()

                val membershipsByContact = membershipDao.getAllMemberships().groupBy { it.contactId }
                val existingDeviceMembershipsByContact =
                    existingDeviceMemberships.groupBy { it.contactId }
                val incomingByContact = importableSnapshotMemberships
                    .groupBy { it.contactId }
                    .mapValues { (_, memberships) ->
                        memberships.distinctBy { it.deviceGroupId }.sortedBy { it.deviceGroupId }
                    }

                incomingByContact.forEach { (contactId, contactMemberships) ->
                    val existingForContact = existingDeviceMembershipsByContact[contactId].orEmpty()
                    val existingAllForContact = membershipsByContact[contactId].orEmpty()
                    val newMemberships = contactMemberships.filter { membership ->
                        val localGroup =
                            upsertedGroupsByDeviceId[membership.deviceGroupId] ?: return@filter false
                        (localGroup.id to contactId) !in existingDeviceMembershipKeys
                    }
                    if (newMemberships.isEmpty()) {
                        return@forEach
                    }

                    val timestampsByDeviceGroupId = DeviceMembershipAssignmentPolicy.assignTimestamps(
                        newDeviceGroupIds = newMemberships.map { it.deviceGroupId },
                        existingDeviceMemberships = existingForContact,
                        existingAllMemberships = existingAllForContact,
                        now = clock()
                    )

                    newMemberships.forEach { membership ->
                        val group =
                            upsertedGroupsByDeviceId[membership.deviceGroupId] ?: return@forEach
                        membershipDao.upsertMembership(
                            GroupMembership(
                                groupId = group.id,
                                contactId = contactId,
                                assignedAt = timestampsByDeviceGroupId.getValue(membership.deviceGroupId),
                                source = GroupSyncSource.DEVICE
                            )
                        )
                    }
                }

                existingDeviceMemberships
                    .filter { (it.groupId to it.contactId) !in incomingMemberships }
                    .forEach { membership ->
                        membershipDao.deleteMembership(membership.groupId, membership.contactId)
                    }
            }

            deviceSyncRingtoneConfirmationController.handleDeviceSync(ringtoneMode())
        }
    }

    override suspend fun acceptPendingDeviceSyncRingtoneChanges(shown: DeviceSyncRingtoneConfirmation): GroupMutationResult {
        return runMutation(GroupMutationAction.SYNC_RINGTONES) {
            deviceSyncRingtoneConfirmationController.acceptPending(shown)
        }
    }

    override fun cancelPendingDeviceSyncRingtoneChanges(shown: DeviceSyncRingtoneConfirmation) {
        deviceSyncRingtoneConfirmationController.cancelPending(shown)
    }

    private suspend fun loadPendingDeviceSyncRingtoneConfirmation(): DeviceSyncRingtoneConfirmation? {
        val deviceMemberships = database.membershipDao.getMembershipsBySource(GroupSyncSource.DEVICE)
        val appliedStates = database.contactRingtoneStateDao.getAppliedStates()
        val contactIds = (deviceMemberships.map { it.contactId } + appliedStates.map { it.contactId })
            .toSet()
        if (contactIds.isEmpty()) {
            return null
        }

        val data = loadRingtoneData(contactIds)
        return DeviceSyncRingtonePreview.calculate(
            contactIds = contactIds,
            membershipsByContact = data.membershipsByContact,
            groupsById = data.groupsById,
            existingStatesByContact = data.statesByContact,
            existingContactIds = ringtoneGateway::existingContactIds
        )
    }

    private data class RingtoneData(
        val membershipsByContact: Map<Long, List<GroupMembership>>,
        val groupsById: Map<Int, Group>,
        val statesByContact: Map<Long, ContactRingtoneState>
    )

    private suspend fun loadRingtoneData(contactIds: Set<Long>): RingtoneData {
        val memberships = contactIds.queryInBatches(database.membershipDao::getMembershipsForContacts)
        val groups = memberships.map(GroupMembership::groupId).distinct()
            .queryInBatches(database.groupDao::getGroupsByIds)
        val states = contactIds.queryInBatches(database.contactRingtoneStateDao::getByContactIds)
        return RingtoneData(
            memberships.groupBy(GroupMembership::contactId),
            groups.associateBy(Group::id),
            states.associateBy(ContactRingtoneState::contactId)
        )
    }

    private suspend fun refreshRingtones(contactIds: Set<Long>): Boolean {
        if (contactIds.isEmpty()) return true
        val data = loadRingtoneData(contactIds)
        var allUpdatesSucceeded = true
        contactIds.forEach { contactId ->
            currentCoroutineContext().ensureActive()
            // Finish one provider write and its Room record together, then honour cancellation.
            val updated = withContext(NonCancellable) {
                refreshRingtone(
                    contactId = contactId,
                    memberships = data.membershipsByContact[contactId].orEmpty(),
                    groupsById = data.groupsById,
                    existingState = data.statesByContact[contactId]
                )
            }
            allUpdatesSucceeded = allUpdatesSucceeded && updated
        }
        return allUpdatesSucceeded
    }

    private suspend fun refreshRingtone(
        contactId: Long,
        memberships: List<GroupMembership>,
        groupsById: Map<Int, Group>,
        existingState: ContactRingtoneState?
    ): Boolean {
        val winner = RingtoneResolution.resolveWinningMembership(groupsById, memberships)
        val stateDao = database.contactRingtoneStateDao

        if (winner == null) {
            if (existingState?.lastAppliedGroupId != null) {
                val restored = ringtoneGateway.restoreRingtone(existingState) ?: return false
                stateDao.upsert(restored)
            }
            return true
        }

        val winnerRingtoneUri = checkNotNull(winner.group.ringtoneUri).toString()
        if (existingState?.lastAppliedGroupId == winner.group.id &&
            existingState.lastAppliedRingtoneUri == winnerRingtoneUri
        ) {
            return true
        }

        val newState = ringtoneGateway.applyGroupRingtone(
            contactId, winner.group.id, winnerRingtoneUri, existingState
        ) ?: return false
        stateDao.upsert(newState)
        return true
    }

    private fun colorForDeviceGroup(deviceGroupId: Long): Color {
        val red = ((deviceGroupId * 53) % 180 + 50).toInt()
        val green = ((deviceGroupId * 97) % 180 + 50).toInt()
        val blue = ((deviceGroupId * 193) % 180 + 50).toInt()
        return Color(red, green, blue, 180)
    }

    private suspend fun ensureMirrorForLocalGroup(
        group: Group,
        contactIds: List<Long>,
        cache: ContactAccountLookupCache
    ): MirrorOutcome {
        if (group.syncSource != GroupSyncSource.LOCAL || group.deviceGroupId != null) {
            return MirrorOutcome(group = group, mirroredToDevice = true)
        }

        var account: ContactAccount? = null
        for (contactId in contactIds) {
            account = deviceGroupWriteGateway.findAccountForContact(contactId, cache)
            if (account != null) {
                break
            }
        }
        val deviceGroupId = deviceGroupWriteGateway.ensureGroup(group.name, account)
            ?: return MirrorOutcome(group = group, mirroredToDevice = false)
        val existingGroup = database.groupDao.getGroupByDeviceGroupId(deviceGroupId)
        if (existingGroup != null && existingGroup.id != group.id) {
            if (!existingGroup.isMembershipEditable) {
                return MirrorOutcome(group = group, mirroredToDevice = false)
            }

            val mergePlan = mergeLocalGroupIntoExistingGroup(
                sourceGroup = group,
                targetGroup = existingGroup
            )
            return MirrorOutcome(
                group = mergePlan.survivingGroup,
                mirroredToDevice = true,
                additionalAffectedContactIds = mergePlan.affectedContactIds
            )
        }
        val mirroredGroup = group.copy(
            deviceGroupId = deviceGroupId,
            accountName = account?.accountName,
            accountType = account?.accountType,
            dataSet = account?.dataSet
        )
        database.groupDao.updateGroup(mirroredGroup)
        return MirrorOutcome(group = mirroredGroup, mirroredToDevice = true)
    }

    private suspend fun mergeLocalGroupIntoExistingGroup(
        sourceGroup: Group,
        targetGroup: Group
    ): GroupMergePlan {
        val sourceMemberships = database.membershipDao.getMembershipsForGroup(sourceGroup.id)
        val targetMemberships = database.membershipDao.getMembershipsForGroup(targetGroup.id)
        val mergePlan = planGroupCollisionMerge(
            sourceGroup = sourceGroup,
            targetGroup = targetGroup,
            sourceMemberships = sourceMemberships,
            targetMemberships = targetMemberships
        )

        database.withTransaction {
            if (mergePlan.survivingGroup != targetGroup) {
                database.groupDao.updateGroup(mergePlan.survivingGroup)
            }
            if (mergePlan.mergedMemberships.isNotEmpty()) {
                database.membershipDao.upsertMemberships(mergePlan.mergedMemberships)
            }
            database.groupDao.deleteGroup(sourceGroup)
        }

        return mergePlan
    }

    private suspend fun runMutation(
        providerFailureAction: GroupMutationAction? = null,
        block: suspend () -> GroupMutationResult
    ): GroupMutationResult {
        return withContext(Dispatchers.IO) {
            mutationLock.withLock { handleMutationErrors(providerFailureAction, block) }
        }
    }

    private suspend fun handleMutationErrors(
        providerFailureAction: GroupMutationAction?,
        block: suspend () -> GroupMutationResult
    ): GroupMutationResult {
        return try {
            block()
        } catch (throwable: Throwable) {
            when (throwable) {
                is CancellationException -> throw throwable
                is SecurityException -> {
                    reportUnexpectedMutationFailure(throwable, providerFailureAction)
                    GroupMutationResult.PermissionDenied
                }
                is Exception -> {
                    GroupSyncDiagnostics.reportFailure(
                        operation = "runMutation",
                        throwable = throwable,
                        context = mapOf("action" to providerFailureAction)
                    )
                    reportUnexpectedMutationFailure(throwable, providerFailureAction)
                    providerFailureAction?.let(GroupMutationResult::ProviderWriteFailed)
                        ?: GroupMutationResult.InvalidRequest
                }

                else -> throw throwable
            }
        }
    }

    private fun reportUnexpectedMutationFailure(
        throwable: Throwable,
        action: GroupMutationAction?
    ) {
        appErrorReporter.report(
            AppError.runtimeUnexpected(
                origin = AppErrorOrigin.GroupMutation,
                title = getString(R.string.app_error_unexpected_title),
                userMessage = getString(R.string.app_error_group_mutation_message),
                throwable = throwable,
                heading = getString(R.string.app_error_group_mutation_heading),
                context = mapOf("action" to action)
            )
        )
    }
}

// Older Android SQLite builds limit statements to 999 bound parameters.
internal suspend fun <Id, Row> Collection<Id>.queryInBatches(
    query: suspend (List<Id>) -> List<Row>
): List<Row> = chunked(999).flatMap { query(it) }
