package de.drvlabs.contactgrouper.contacts

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.toMutableStateMap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import de.drvlabs.contactgrouper.R
import de.drvlabs.contactgrouper.Screen
import de.drvlabs.contactgrouper.groups.Group
import de.drvlabs.contactgrouper.groups.GroupMutationResult
import de.drvlabs.contactgrouper.groups.isSuccess
import de.drvlabs.contactgrouper.search.SearchTextField
import de.drvlabs.contactgrouper.search.contactSearchIndex
import de.drvlabs.contactgrouper.ui.theme.readableContentColorFor
import de.drvlabs.contactgrouper.groups.MembershipEdit
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsMainScreen(
    navController: NavController,
    state: ContactsListState,
    groups: List<Group>,
    onCreateContact: () -> Unit,
    onSetContactsGroups: suspend (MembershipEdit.Bulk) -> GroupMutationResult,
    hasSeenMultipleGroupsRingtoneInfo: Boolean = true,
    onMultipleGroupsRingtoneInfoAcknowledged: () -> Unit = {}
) {
    var selectedContacts by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val isInSelectionMode = selectedContacts.isNotEmpty()
    var showAssignGroupDialog by remember { mutableStateOf(false) }
    var multipleGroupsRingtoneInfo by remember { mutableStateOf<MultipleGroupsRingtoneInfo?>(null) }
    val searchIndex = remember(state.contacts, groups) {
        contactSearchIndex(state.contacts, groups)
    }
    var filter by rememberSaveable { mutableStateOf<ContactFilter>(ContactFilter.All) }
    val activeFilter = filter.takeUnless { selected ->
        selected is ContactFilter.InGroup && groups.none { it.id == selected.id }
    } ?: ContactFilter.All
    val filteredContacts = remember(searchIndex, searchQuery, activeFilter) {
        val matches = searchIndex.filter(searchQuery)
        if (activeFilter == ContactFilter.All) matches else matches.filter(activeFilter::matches)
    }

    BackHandler(enabled = isInSelectionMode) {
        selectedContacts = emptySet()
    }

    LaunchedEffect(state.contacts) {
        val contactIds = state.contacts.map(Contact::id).toSet()
        selectedContacts = selectedContacts intersect contactIds
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxSize()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchTextField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    label = activeFilter.searchLabel(groups),
                    modifier = Modifier.weight(1f)
                )
                ContactFilterButton(activeFilter, state.contacts, groups) { filter = it }
            }
            when {
                state.contacts.isEmpty() -> {
                    ContactsEmptyMessage(
                        messageResId = R.string.contacts_empty,
                        modifier = Modifier.weight(1f)
                    )
                }
                filteredContacts.isEmpty() -> {
                    ContactsEmptyMessage(
                        messageResId = when {
                            searchQuery.isNotBlank() -> R.string.contacts_search_empty
                            activeFilter == ContactFilter.Ungrouped -> R.string.all_grouped
                            else -> R.string.contacts_filter_empty
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                else -> {
                    ContactList(
                        modifier = Modifier.weight(1f),
                        contacts = filteredContacts,
                        groups = groups,
                        selectedContacts = selectedContacts,
                        onContactClick = { contact ->
                            if (isInSelectionMode) {
                                selectedContacts = if (contact.id in selectedContacts) {
                                    selectedContacts - contact.id
                                } else {
                                    selectedContacts + contact.id
                                }
                            } else {
                                navController.navigate(Screen.ContactDetails.createRoute(contact.id))
                            }
                        },
                        onContactLongClick = { contact ->
                            selectedContacts = selectedContacts + contact.id
                        }
                    )
                }
            }
            if (isInSelectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { selectedContacts = emptySet() }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { showAssignGroupDialog = true }) {
                        Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.contacts_assign_groups, selectedContacts.size))
                    }
                }
            }
        }

        if (!isInSelectionMode) {
            FloatingActionButton(
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 16.dp, end = 24.dp),
                onClick = onCreateContact
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.contact_create))
            }
        }

        if (showAssignGroupDialog) {
            val selectedContactModels = state.contacts.filter { it.id in selectedContacts }
            AssignToGroupDialog(
                groups = groups,
                selectedContacts = selectedContactModels,
                onDismiss = { showAssignGroupDialog = false },
                onAssign = { edit, contactGroupIds ->
                    if (onSetContactsGroups(edit).isSuccess) {
                        multipleGroupsRingtoneInfo =
                            findMultipleGroupsRingtoneInfoAfterAssignments(
                                contacts = state.contacts,
                                groups = groups,
                                assignedEditableGroupIdsByContact = contactGroupIds,
                                hasSeenMultipleGroupsRingtoneInfo = hasSeenMultipleGroupsRingtoneInfo
                            )
                        selectedContacts = emptySet()
                        showAssignGroupDialog = false
                    }
                }
            )
        }

        multipleGroupsRingtoneInfo?.let { info ->
            MultipleGroupsRingtoneInfoDialog(
                info = info,
                onAcknowledge = {
                    multipleGroupsRingtoneInfo = null
                    onMultipleGroupsRingtoneInfoAcknowledged()
                }
            )
        }
    }
}

@Composable
private fun ContactsEmptyMessage(
    @StringRes messageResId: Int,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(messageResId),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AssignToGroupDialog(
    groups: List<Group>,
    selectedContacts: List<Contact>,
    onDismiss: () -> Unit,
    onAssign: suspend (MembershipEdit.Bulk, Map<Long, List<Int>>) -> Unit
) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val editableGroups = groups.filter { it.isMembershipEditable }
    val initialGroupStates = remember(selectedContacts, editableGroups) {
        initialBulkGroupMembershipStates(selectedContacts, editableGroups)
    }
    val groupStates = remember(initialGroupStates) { initialGroupStates.toList().toMutableStateMap() }

    fun cycleGroupState(groupId: Int) {
        groupStates[groupId] = nextBulkGroupMembershipState(groupStates.getValue(groupId))
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.contacts_manage_groups)) },
        text = {
            if (editableGroups.isEmpty()) {
                Text(stringResource(R.string.contacts_no_editable_groups))
            } else {
                LazyColumn {
                    items(editableGroups) { group ->
                        val state = groupStates.getValue(group.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable { cycleGroupState(group.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TriStateCheckbox(
                                state = state.toToggleableState(),
                                onClick = { cycleGroupState(group.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary
                                )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(text = group.name)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    saving = true
                    val changes = groupStates.filter { (id, value) -> value != initialGroupStates[id] }
                        .mapValues { it.value == BulkGroupMembershipState.Selected }
                    val edit = MembershipEdit.Bulk(selectedContacts.map { it.id }.toSet(), changes)
                    val selections = buildBulkContactGroupSelections(selectedContacts, editableGroups, groupStates)
                    scope.launch {
                        try { onAssign(edit, selections) } finally { saving = false }
                    }
                },
                enabled = !saving && selectedContacts.isNotEmpty() && groupStates.toMap() != initialGroupStates
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private fun BulkGroupMembershipState.toToggleableState(): ToggleableState {
    return when (this) {
        BulkGroupMembershipState.Selected -> ToggleableState.On
        BulkGroupMembershipState.Partial -> ToggleableState.Indeterminate
        BulkGroupMembershipState.Unselected -> ToggleableState.Off
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ContactList(
    modifier: Modifier = Modifier,
    contacts: List<Contact>,
    groups: List<Group> = emptyList(),
    selectedContacts: Set<Long> = emptySet(),
    onContactClick: (Contact) -> Unit,
    onContactLongClick: ((Contact) -> Unit)? = null
) {
    val groupedContacts = remember(contacts) {
        contacts.groupBy { it.displayName.firstOrNull()?.uppercase() ?: "#" }
    }
    val groupsById = remember(groups) { groups.associateBy(Group::id) }
    val haptic = LocalHapticFeedback.current

    LazyColumn(
        contentPadding = PaddingValues(bottom = if (onContactLongClick != null && selectedContacts.isEmpty()) 88.dp else 0.dp),
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        groupedContacts.forEach { (initial, contactsInGroup) ->
            stickyHeader {
                Text(
                    text = initial,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(start = 32.dp, top = 6.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item { Spacer(Modifier.size(8.dp)) }

            itemsIndexed(contactsInGroup, key = { _, contact -> contact.id }) { index, contact ->
                ContactRow(
                    contact = contact,
                    first = index == 0,
                    last = index == contactsInGroup.lastIndex,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    selected = contact.id in selectedContacts,
                    groups = contact.groupIds.mapNotNull(groupsById::get),
                    onLongClick = onContactLongClick?.let { select ->
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            select(contact)
                        }
                    },
                    onClick = { onContactClick(contact) }
                )
            }

            item { Spacer(modifier = Modifier.size(8.dp)) }
        }
    }
}

@Composable
internal fun ContactRow(
    contact: Contact,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    groups: List<Group> = emptyList(),
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val top = if (first) 24.dp else 8.dp
    val bottom = if (last) 24.dp else 8.dp
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().padding(bottom = if (last) 0.dp else 2.dp),
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = if (selected) colors.tertiaryContainer else colors.surface
    ) {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ContactAvatar(contact, Modifier.size(40.dp), selected)
            Column(Modifier.weight(1f)) {
                Text(
                    contact.displayName,
                    color = if (selected) colors.onTertiaryContainer else colors.onSurface,
                    style = MaterialTheme.typography.bodyLarge
                )
                if (groups.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    GroupTags(groups, contact.effectiveRingtoneGroupId)
                }
            }
        }
    }
}

@Composable
private fun ContactAvatar(contact: Contact, modifier: Modifier, selected: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.clip(CircleShape).background(if (selected) colors.tertiary else colors.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(Icons.Default.Check, stringResource(R.string.contacts_selected), tint = colors.onTertiary)
        } else {
            val photo = contact.photoModel(LocalContext.current)
            if (photo != null) {
                AsyncImage(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                val initials = remember(contact.displayName) {
                    val words = contact.displayName.trim().split(' ').filter(String::isNotEmpty)
                    listOfNotNull(words.firstOrNull(), words.lastOrNull()?.takeIf { words.size > 1 })
                        .joinToString("") { it.take(1).uppercase() }.ifEmpty { "#" }
                }
                Text(initials, color = colors.onPrimaryContainer, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun GroupTags(groups: List<Group>, effectiveId: Int?) {
    // Keep the group that supplies the ringtone visible even when it was assigned earlier.
    val effective = groups.find { it.id == effectiveId }
    val visible = if (effective != null && effective !in groups.take(2)) {
        listOf(groups.first(), effective)
    } else groups.take(2)

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        visible.forEach { group ->
            GroupBadge(group, group.id == effectiveId)
        }
        if (groups.size > visible.size) {
            Text(
                text = "+${groups.size - visible.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }
    }
}

@Composable
private fun GroupBadge(group: Group, isEffective: Boolean) {
    val fill = remember(group.color) {
        // Keep the chosen hue and give small labels a solid, saturated fill in either theme.
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(group.color.toArgb(), hsl)
        if (hsl[1] > 0.1f) {
            hsl[1] = hsl[1].coerceIn(0.7f, 0.95f)
            hsl[2] = if (hsl[0] in 25f..65f) 0.58f else 0.46f
        }
        Color(ColorUtils.HSLToColor(hsl))
    }
    Surface(
        color = fill,
        contentColor = readableContentColorFor(fill),
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                group.name,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (isEffective) {
                Spacer(Modifier.width(3.dp))
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = stringResource(R.string.contacts_controls_ringtone),
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}
