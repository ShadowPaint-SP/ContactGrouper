package de.drvlabs.contactgrouper.contacts

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import de.drvlabs.contactgrouper.ui.theme.visibleGroupColor
import androidx.compose.material3.FilterChip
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
    var ungrouped by rememberSaveable { mutableStateOf(false) }
    val ungroupedCount = remember(state.contacts) { state.contacts.count { it.groupIds.isEmpty() } }
    val filteredContacts = remember(searchIndex, searchQuery, ungrouped) {
        val matches = searchIndex.filter(searchQuery)
        if (ungrouped) matches.filter { it.groupIds.isEmpty() } else matches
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
            SearchTextField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                label = stringResource(R.string.contacts_search_label),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )

            if (state.contacts.isNotEmpty()) {
                FilterChip(
                    selected = ungrouped,
                    onClick = { ungrouped = !ungrouped },
                    label = { Text(stringResource(R.string.ungrouped, ungroupedCount)) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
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
                        messageResId = if (ungrouped && ungroupedCount == 0) R.string.all_grouped
                            else R.string.contacts_search_empty,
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
    val context = LocalContext.current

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
                val isSelected = selectedContacts.contains(contact.id)
                val cardContainerColor = if (isSelected) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                }
                val largeRadius = 24.dp
                val smallRadius = 8.dp
                val cardShape = when {
                    contactsInGroup.size == 1 -> RoundedCornerShape(largeRadius)
                    index == 0 -> RoundedCornerShape(
                        topStart = largeRadius,
                        topEnd = largeRadius,
                        bottomStart = smallRadius,
                        bottomEnd = smallRadius
                    )

                    index == contactsInGroup.size - 1 -> RoundedCornerShape(
                        topStart = smallRadius,
                        topEnd = smallRadius,
                        bottomStart = largeRadius,
                        bottomEnd = largeRadius
                    )

                    else -> RoundedCornerShape(smallRadius)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = if (index < contactsInGroup.lastIndex) 2.dp else 0.dp)
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = cardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = cardContainerColor
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onContactClick(contact) },
                                    onLongClick = onContactLongClick?.let { select ->
                                        {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            select(contact)
                                        }
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = stringResource(R.string.contacts_selected),
                                        tint = MaterialTheme.colorScheme.onTertiary
                                    )
                                } else {
                                    val photoModel = contact.photoModel(context)
                                    if (photoModel != null) {
                                        AsyncImage(
                                            model = photoModel,
                                            contentDescription = contact.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = initial,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.displayName,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyLarge
                                )

                                val contactGroups = contact.groupIds.mapNotNull(groupsById::get)
                                if (contactGroups.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow {
                                        contactGroups.take(3).forEach { group ->
                                            GroupBadge(
                                                group = group,
                                                isEffective = contact.effectiveRingtoneGroupId == group.id,
                                                backdropColor = cardContainerColor
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        if (contactGroups.size > 3) {
                                            Text(
                                                text = "+${contactGroups.size - 3}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.size(8.dp)) }
        }
    }
}

@Composable
fun GroupBadge(
    group: Group,
    isEffective: Boolean,
    backdropColor: Color,
    modifier: Modifier = Modifier
) {
    val badgeColor = visibleGroupColor(group.color, backdropColor)
    val badgeContentColor = readableContentColorFor(badgeColor)

    Surface(
        modifier = modifier
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(8.dp)),
        color = badgeColor,
        contentColor = badgeContentColor,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = group.name,
                style = MaterialTheme.typography.labelSmall,
                color = badgeContentColor
            )
            if (isEffective) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = stringResource(R.string.contacts_controls_ringtone),
                    modifier = Modifier.size(12.dp),
                    tint = badgeContentColor
                )
            }
        }
    }
}
