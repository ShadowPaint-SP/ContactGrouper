package de.drvlabs.contactgrouper.groups

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import de.drvlabs.contactgrouper.contacts.Contact
import androidx.navigation.compose.rememberNavController
import de.drvlabs.contactgrouper.contacts.ContactsListState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GroupDetailScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun memberPickerExcludesExistingMembersAndKeepsSelectionsAcrossSearches() {
        var saved = emptySet<Long>()
        val contacts = listOf("Ada", "Ben", "Clara").mapIndexed { index, name ->
            Contact(index.toLong(), name, null, null, customRingtone = null,
                groupIds = if (index == 0) listOf(7) else emptyList())
        }
        composeRule.setContent {
            GroupDetailScreen(
                rememberNavController(), 7, ContactsListState(contacts),
                GroupsListState(listOf(Group(7, "Family", Color.Blue))),
                onEdit = { _, _ -> error("unused") },
                onAddMembers = {
                    saved = it
                    GroupMutationResult.Success
                },
                onChangeRingtone = { error("unused") },
                onDeleteGroup = { error("unused") }
            )
        }
        composeRule.onNodeWithText("Add members").performClick()
        composeRule.onAllNodesWithText("Ada").assertCountEquals(0)
        composeRule.onNodeWithText("Ben").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Cla")
        composeRule.onNodeWithText("Clara").performClick()
        composeRule.onNodeWithText("Add (2)").performClick()
        composeRule.runOnIdle { assertEquals(setOf(1L, 2L), saved) }
    }

    @Test
    fun deviceBackedGroupDeleteShowsDeviceWideWarningAndCancelDoesNotDelete() {
        var deleteCalls = 0

        composeRule.setContent {
            GroupDetailScreen(
                navController = rememberNavController(),
                groupId = 7,
                contactState = ContactsListState(),
                groupState = GroupsListState(
                    groups = listOf(
                        Group(
                            id = 7,
                            name = "Work",
                            color = Color.Red,
                            deviceGroupId = 88L
                        )
                    )
                ),
                onEdit = { _, _ -> error("unused") },
                onAddMembers = { error("unused") },
                onChangeRingtone = { GroupMutationResult.Success },
                onDeleteGroup = {
                    deleteCalls += 1
                    GroupMutationResult.Success
                }
            )
        }

        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithText("Delete Group From Device").performClick()

        composeRule.onNodeWithText("Delete Group From Device?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Deleting this group will remove it from this app and from the device's contact groups."
        ).assertIsDisplayed()

        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onAllNodesWithText("Delete Group From Device?").assertCountEquals(0)
        assertEquals(0, deleteCalls)
    }

    @Test
    fun localOnlyGroupDeleteUsesLocalWarningAndConfirmsDeletion() {
        var deleteCalls = 0

        composeRule.setContent {
            GroupDetailScreen(
                navController = rememberNavController(),
                groupId = 3,
                contactState = ContactsListState(),
                groupState = GroupsListState(
                    groups = listOf(
                        Group(
                            id = 3,
                            name = "Family",
                            color = Color.Blue
                        )
                    )
                ),
                onEdit = { _, _ -> error("unused") },
                onAddMembers = { error("unused") },
                onChangeRingtone = { GroupMutationResult.Success },
                onDeleteGroup = {
                    deleteCalls += 1
                    GroupMutationResult.Success
                }
            )
        }

        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithText("Delete Group").performClick()

        composeRule.onNodeWithText("Delete Group?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Deleting this group will remove it from this app. Contacts will stay on your device."
        ).assertIsDisplayed()

        composeRule.onNodeWithText("Delete Group").performClick()
        assertEquals(1, deleteCalls)
    }
}
