package de.drvlabs.contactgrouper.groups

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceSyncRingtoneConfirmationTest {

    @Test
    fun `preview counts ringtone contacts and involved groups`() = runBlocking {
        val preview = DeviceSyncRingtonePreview.calculate(
            contactIds = setOf(10L, 11L, 12L, 13L),
            membershipsByContact = mapOf(
                10L to listOf(
                    GroupMembership(
                        groupId = 1,
                        contactId = 10L,
                        assignedAt = 10L,
                        source = GroupSyncSource.DEVICE
                    )
                ),
                11L to listOf(
                    GroupMembership(
                        groupId = 1,
                        contactId = 11L,
                        assignedAt = 10L,
                        source = GroupSyncSource.DEVICE
                    ),
                    GroupMembership(
                        groupId = 2,
                        contactId = 11L,
                        assignedAt = 20L,
                        source = GroupSyncSource.DEVICE
                    )
                ),
                13L to listOf(
                    GroupMembership(
                        groupId = 2,
                        contactId = 13L,
                        assignedAt = 20L,
                        source = GroupSyncSource.DEVICE
                    )
                )
            ),
            groupsById = listOf(
                ringtoneGroup(id = 1),
                ringtoneGroup(id = 2)
            ).associateBy(Group::id),
            existingStatesByContact = mapOf(
                11L to ContactRingtoneState(
                    contactId = 11L,
                    baselineRingtoneUri = "baseline",
                    lastAppliedGroupId = 1,
                    lastAppliedRingtoneUri = "ringtone-1"
                ),
                12L to ContactRingtoneState(
                    contactId = 12L,
                    baselineRingtoneUri = "baseline",
                    lastAppliedGroupId = 1,
                    lastAppliedRingtoneUri = "ringtone-1"
                ),
                13L to ContactRingtoneState(
                    contactId = 13L,
                    baselineRingtoneUri = "baseline",
                    lastAppliedGroupId = 2,
                    lastAppliedRingtoneUri = "ringtone-2"
                )
            ),
            existingContactIds = { it },
            ringtoneUriForGroup = { group -> "ringtone-${group.id}" }
        )

        checkNotNull(preview)
        assertEquals(setOf(10L, 11L, 12L), preview.contactIds)
        assertEquals(setOf(1, 2), preview.groupIds)
        assertEquals(3, preview.ringtoneCount)
        assertEquals(3, preview.contactCount)
        assertEquals(2, preview.groupCount)
    }

    @Test
    fun `preview is empty when no contact ringtone would change`() = runBlocking {
        val preview = DeviceSyncRingtonePreview.calculate(
            contactIds = setOf(20L),
            membershipsByContact = mapOf(
                20L to listOf(
                    GroupMembership(
                        groupId = 3,
                        contactId = 20L,
                        assignedAt = 10L,
                        source = GroupSyncSource.DEVICE
                    )
                )
            ),
            groupsById = mapOf(3 to ringtoneGroup(id = 3)),
            existingStatesByContact = mapOf(
                20L to ContactRingtoneState(
                    contactId = 20L,
                    baselineRingtoneUri = "baseline",
                    lastAppliedGroupId = 3,
                    lastAppliedRingtoneUri = "ringtone-3"
                )
            ),
            existingContactIds = { it },
            ringtoneUriForGroup = { group -> "ringtone-${group.id}" }
        )

        assertNull(preview)
    }

    @Test
    fun `sync skips missing contacts but restores existing former group members`() = runBlocking {
        val states = mapOf(
            10L to ContactRingtoneState(10L, "original", 1, "family"),
            11L to ContactRingtoneState(11L, null, 2, "friends")
        )
        for (mode in DeviceSyncRingtoneMode.entries) {
            val writes = mutableListOf<Long>()
            val controller = DeviceSyncRingtoneConfirmationController(
                loadPendingPreview = {
                    DeviceSyncRingtonePreview.calculate(
                        contactIds = states.keys,
                        membershipsByContact = emptyMap(),
                        groupsById = emptyMap(),
                        existingStatesByContact = states,
                        existingContactIds = { it - 10L }
                    )
                },
                applyRingtoneChanges = { ids ->
                    writes += ids
                    10L !in ids
                }
            )

            assertEquals(GroupMutationResult.Success, controller.handleDeviceSync(mode))
            if (mode == DeviceSyncRingtoneMode.RequireConfirmation) {
                val preview = checkNotNull(controller.pendingConfirmation.value)
                assertEquals(setOf(11L), preview.contactIds)
                assertEquals(setOf(2), preview.groupIds)
                assertEquals(GroupMutationResult.Success, controller.acceptPending(preview))
            }
            assertNull(controller.pendingConfirmation.value)
            assertEquals(listOf(11L), writes)
        }
    }

    @Test
    fun `a rejected ringtone write closes the accepted prompt and reports a ringtone failure`() = runBlocking {
        val controller = DeviceSyncRingtoneConfirmationController(
            loadPendingPreview = { DeviceSyncRingtoneConfirmation(setOf(10L), setOf(1)) },
            applyRingtoneChanges = { false }
        )
        val failure = GroupMutationResult.ProviderWriteFailed(GroupMutationAction.SYNC_RINGTONES)

        controller.handleDeviceSync(DeviceSyncRingtoneMode.RequireConfirmation)
        val shown = checkNotNull(controller.pendingConfirmation.value)
        assertEquals(failure, controller.acceptPending(shown))
        assertNull(controller.pendingConfirmation.value)
        assertEquals(failure, controller.handleDeviceSync(DeviceSyncRingtoneMode.ApplyImmediately))
    }

    @Test
    fun `an older dialog cannot approve or dismiss a replacement batch`() = runBlocking {
        val shown = DeviceSyncRingtoneConfirmation(setOf(10L), setOf(1))
        val replacement = DeviceSyncRingtoneConfirmation(setOf(11L), setOf(1))
        var preview = shown
        val controller = DeviceSyncRingtoneConfirmationController(
            loadPendingPreview = { preview },
            applyRingtoneChanges = { error("Unconfirmed batch") }
        )
        controller.handleDeviceSync(DeviceSyncRingtoneMode.RequireConfirmation)
        preview = replacement
        controller.handleDeviceSync(DeviceSyncRingtoneMode.RequireConfirmation)

        controller.acceptPending(shown)
        controller.cancelPending(shown)
        assertEquals(replacement, controller.pendingConfirmation.value)
    }

    @Test
    fun `cancel leaves pending ringtone changes unapplied and allows later prompt`() = runBlocking {
        val confirmation = DeviceSyncRingtoneConfirmation(
            contactIds = setOf(30L),
            groupIds = setOf(4)
        )
        val appliedContacts = mutableListOf<Set<Long>>()
        val controller = DeviceSyncRingtoneConfirmationController(
            loadPendingPreview = { confirmation },
            applyRingtoneChanges = { contactIds ->
                appliedContacts += contactIds
                true
            }
        )

        assertEquals(
            GroupMutationResult.Success,
            controller.handleDeviceSync(DeviceSyncRingtoneMode.RequireConfirmation)
        )
        assertEquals(confirmation, controller.pendingConfirmation.value)

        controller.cancelPending(confirmation)

        assertNull(controller.pendingConfirmation.value)
        assertEquals(emptyList<Set<Long>>(), appliedContacts)

        assertEquals(
            GroupMutationResult.Success,
            controller.handleDeviceSync(DeviceSyncRingtoneMode.RequireConfirmation)
        )
        assertEquals(confirmation, controller.pendingConfirmation.value)
    }

    @Test
    fun `accept applies pending ringtone changes and clears prompt`() = runBlocking {
        val confirmation = DeviceSyncRingtoneConfirmation(
            contactIds = setOf(40L, 41L),
            groupIds = setOf(5)
        )
        val appliedContacts = mutableListOf<Set<Long>>()
        val controller = DeviceSyncRingtoneConfirmationController(
            loadPendingPreview = { confirmation },
            applyRingtoneChanges = { contactIds ->
                appliedContacts += contactIds
                true
            }
        )

        controller.handleDeviceSync(DeviceSyncRingtoneMode.RequireConfirmation)
        val result = controller.acceptPending(confirmation)

        assertEquals(GroupMutationResult.Success, result)
        assertNull(controller.pendingConfirmation.value)
        assertEquals(listOf(setOf(40L, 41L)), appliedContacts)
    }

    @Test
    fun `auto sync applies ringtone changes without prompting`() = runBlocking {
        val confirmation = DeviceSyncRingtoneConfirmation(
            contactIds = setOf(50L),
            groupIds = setOf(6)
        )
        val appliedContacts = mutableListOf<Set<Long>>()
        val controller = DeviceSyncRingtoneConfirmationController(
            loadPendingPreview = { confirmation },
            applyRingtoneChanges = { contactIds ->
                appliedContacts += contactIds
                true
            }
        )

        val result = controller.handleDeviceSync(DeviceSyncRingtoneMode.ApplyImmediately)

        assertEquals(GroupMutationResult.Success, result)
        assertNull(controller.pendingConfirmation.value)
        assertEquals(listOf(setOf(50L)), appliedContacts)
    }

    private fun ringtoneGroup(id: Int): Group {
        return Group(
            id = id,
            name = "Group $id",
            color = Color.Red
        )
    }
}
