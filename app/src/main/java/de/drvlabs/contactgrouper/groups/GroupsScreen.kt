package de.drvlabs.contactgrouper.groups

import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.text.style.TextOverflow
import de.drvlabs.contactgrouper.search.contactSearchIndex
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import de.drvlabs.contactgrouper.R
import de.drvlabs.contactgrouper.Screen
import de.drvlabs.contactgrouper.contacts.ContactRow
import de.drvlabs.contactgrouper.contacts.ContactsListState
import de.drvlabs.contactgrouper.search.SearchTextField
import de.drvlabs.contactgrouper.search.groupSearchIndex
import de.drvlabs.contactgrouper.ui.theme.readableContentColorFor
import de.drvlabs.contactgrouper.ui.theme.visibleGroupColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun GroupsMainScreen(
    navController: NavController,
    contactState: ContactsListState,
    groupState: GroupsListState,
    onRefresh: suspend () -> Unit,
    onDeleteGroups: suspend (List<Int>) -> GroupMutationResult
) {
    val allContacts = contactState.contacts
    val memberCounts = remember(allContacts) {
        allContacts.asSequence().flatMap { it.groupIds }.groupingBy { it }.eachCount()
    }
    val coroutineScope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var selectedGroups by rememberSaveable { mutableStateOf(emptySet<Int>()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val minimumRefreshIndicatorMillis = 350L
    val isInSelectionMode = selectedGroups.isNotEmpty()
    val selectedGroupModels = groupState.groups.filter { it.id in selectedGroups }
    val deletableSelectedGroups = selectedGroupModels.filter { it.canDelete }
    val searchIndex = remember(groupState.groups, allContacts) {
        groupSearchIndex(groupState.groups, allContacts)
    }
    val filteredGroups = remember(searchIndex, searchQuery) { searchIndex.filter(searchQuery) }

    BackHandler(enabled = isInSelectionMode) {
        selectedGroups = emptySet()
    }

    LaunchedEffect(groupState.groups) {
        val groupIds = groupState.groups.map { it.id }.toSet()
        selectedGroups = selectedGroups intersect groupIds
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        PullToRefreshBox(
            modifier = Modifier.fillMaxSize(),
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) {
                    return@PullToRefreshBox
                }
                coroutineScope.launch {
                    isRefreshing = true
                    val refreshStartedAt = System.currentTimeMillis()
                    try {
                        onRefresh()
                    } finally {
                        val elapsed = System.currentTimeMillis() - refreshStartedAt
                        val remaining = minimumRefreshIndicatorMillis - elapsed
                        if (remaining > 0) {
                            delay(remaining)
                        }
                        isRefreshing = false
                    }
                }
            }
        ) {
            if (groupState.groups.isEmpty()) {
                GroupsEmptyMessage(messageResId = R.string.groups_empty)
                EmptyGroupsArrow(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (-58).dp, y = (-66).dp)
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    SearchTextField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        label = stringResource(R.string.groups_search_label),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )

                    if (filteredGroups.isEmpty()) {
                        GroupsEmptyMessage(
                            messageResId = R.string.groups_search_empty,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 320.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                bottom = 88.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(filteredGroups, key = Group::id) { group ->
                                val memberCount = memberCounts[group.id] ?: 0
                                GroupCard(
                                    group = group,
                                    memberCount = memberCount,
                                    isSelected = group.id in selectedGroups,
                                    onClick = {
                                        if (isInSelectionMode) {
                                            selectedGroups = if (group.id in selectedGroups) {
                                                selectedGroups - group.id
                                            } else {
                                                selectedGroups + group.id
                                            }
                                        } else {
                                            navController.navigate(
                                                Screen.GroupDetails.createRoute(group.id)
                                            )
                                        }
                                    },
                                    onLongClick = {
                                        selectedGroups = selectedGroups + group.id
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isInSelectionMode) {
            val canDeleteSelection = deletableSelectedGroups.isNotEmpty()
            FloatingActionButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 16.dp, end = 24.dp)
                    .semantics {
                        if (!canDeleteSelection) {
                            disabled()
                        }
                    },
                onClick = {
                    if (canDeleteSelection) {
                        showDeleteConfirmation = true
                    }
                },
                containerColor = if (canDeleteSelection) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (canDeleteSelection) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = if (canDeleteSelection) {
                        stringResource(R.string.groups_delete_selected)
                    } else {
                        stringResource(R.string.groups_no_selected_deletable)
                    }
                )
            }
        } else {
            FloatingActionButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 16.dp, end = 24.dp),
                onClick = { navController.navigate(Screen.AddGroup.route) }
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.groups_add))
            }
        }

        if (showDeleteConfirmation) {
            val confirmation = buildGroupDeletionConfirmation(selectedGroupModels)
            val blockedMessage = if (confirmation.blockedCount > 0) {
                pluralStringResource(
                    R.plurals.delete_selected_read_only_blocked_message,
                    confirmation.blockedCount,
                    confirmation.blockedCount
                )
            } else {
                ""
            }
            AlertDialog(
                onDismissRequest = { showDeleteConfirmation = false },
                title = { Text(stringResource(confirmation.titleResId)) },
                text = {
                    Text(
                        pluralStringResource(
                            confirmation.messagePluralResId,
                            confirmation.deletableCount,
                            confirmation.deletableCount,
                            blockedMessage
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = deletableSelectedGroups.isNotEmpty(),
                        onClick = {
                            coroutineScope.launch {
                                val result = onDeleteGroups(deletableSelectedGroups.map { it.id })
                                if (result.isSuccess) {
                                    selectedGroups = emptySet()
                                    showDeleteConfirmation = false
                                }
                            }
                        }
                    ) {
                        Text(stringResource(confirmation.confirmLabelResId))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirmation = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun GroupsEmptyMessage(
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

@Composable
private fun EmptyGroupsArrow(modifier: Modifier = Modifier) {
    val arrowColor = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .size(96.dp)
            .clearAndSetSemantics { }
    ) {
        val stroke = Stroke(
            width = 4.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val arrow = Path().apply {
            moveTo(size.width * 0.08f, size.height * 0.12f)
            cubicTo(
                size.width * 0.30f,
                size.height * 0.08f,
                size.width * 0.28f,
                size.height * 0.48f,
                size.width * 0.55f,
                size.height * 0.52f
            )
            cubicTo(
                size.width * 0.70f,
                size.height * 0.55f,
                size.width * 0.78f,
                size.height * 0.72f,
                size.width * 0.90f,
                size.height * 0.86f
            )
        }
        val arrowHead = Path().apply {
            moveTo(size.width * 0.66f, size.height * 0.82f)
            lineTo(size.width * 0.90f, size.height * 0.86f)
            lineTo(size.width * 0.82f, size.height * 0.62f)
        }

        drawPath(arrow, color = arrowColor, style = stroke)
        drawPath(arrowHead, color = arrowColor, style = stroke)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupCard(
    group: Group,
    memberCount: Int,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        visibleGroupColor(group.color, MaterialTheme.colorScheme.surfaceContainer)
    }
    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        readableContentColorFor(containerColor)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = group.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = contentColor
                )
                if (group.ringtoneUri != null && !isSelected) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = stringResource(R.string.group_ringtone))
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.contacts_selected),
                        tint = contentColor
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = pluralStringResource(R.plurals.group_member_count, memberCount, memberCount),
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddGroupScreen(
    navController: NavController,
    state: AddGroupState,
    onColorChange: (Color) -> Unit,
    onNameChange: (String) -> Unit,
    onRingtoneSelected: (Uri?) -> Unit,
    onCancel: () -> Unit,
    onSave: suspend () -> GroupMutationResult
) {
    var nameErrorMessageResId by rememberSaveable { mutableStateOf<Int?>(null) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(nameErrorMessageResId) {
        if (nameErrorMessageResId != null) {
            delay(2_000)
            nameErrorMessageResId = null
        }
    }

    val pickRingtone = rememberRingtonePicker(state.ringtoneUri, onRingtoneSelected)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.groups_add_new)) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(
                            Icons.Default.ArrowBackIosNew,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            if (state.name.isBlank()) {
                                nameErrorMessageResId = R.string.groups_name_empty_error
                                return@Button
                            }

                            coroutineScope.launch {
                                val result = onSave()
                                when (result) {
                                    GroupMutationResult.Success -> navController.popBackStack()
                                    GroupMutationResult.ReservedSystemGroupName -> {
                                        nameErrorMessageResId =
                                            R.string.mutation_reserved_system_group_name
                                    }
                                    else -> Unit
                                }
                            }
                        },
                        modifier = Modifier.padding(end = 24.dp)
                    ) {
                        Icon(
                            Icons.Default.Save,
                            contentDescription = stringResource(R.string.groups_save),
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(stringResource(R.string.action_save))
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedTextField(
                    value = state.name,
                    onValueChange = {
                        onNameChange(it)
                        nameErrorMessageResId = null
                    },
                    label = { Text(stringResource(R.string.groups_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = nameErrorMessageResId != null,
                    singleLine = true
                )

                GroupColors(state.color, onColorChange)
                Button(onClick = pickRingtone) {
                    Text(
                        if (state.ringtoneUri == null) {
                            stringResource(R.string.groups_assign_ringtone)
                        } else {
                            stringResource(R.string.groups_change_ringtone)
                        }
                    )
                }

                state.ringtoneUri?.let {
                    Text(stringResource(R.string.groups_ringtone_selected, ringtoneTitle(it)))
                    PreviewTone(it)
                }
            }

            nameErrorMessageResId?.let { messageResId ->
                Text(
                    text = stringResource(messageResId),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailScreen(
    navController: NavController,
    groupId: Int,
    contactState: ContactsListState,
    groupState: GroupsListState,
    onEdit: suspend (String, Color) -> GroupMutationResult,
    onAddMembers: suspend (Set<Long>) -> GroupMutationResult,
    onChangeRingtone: suspend (Uri?) -> GroupMutationResult,
    onDeleteGroup: suspend () -> GroupMutationResult
) {
    val group = groupState.groups.find { it.id == groupId }
    val allContacts = contactState.contacts
    val members = remember(groupId, allContacts) { allContacts.filter { groupId in it.groupIds } }
    var searching by rememberSaveable(groupId) { mutableStateOf(false) }
    var query by rememberSaveable(groupId) { mutableStateOf("") }
    fun closeSearch() {
        searching = false
        query = ""
    }
    BackHandler(enabled = searching) { closeSearch() }
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    var editing by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var pendingTone by rememberSaveable { mutableStateOf<Uri?>(null) }
    val pickRingtone = rememberRingtonePicker(group?.ringtoneUri) { uri ->
        pendingTone = uri
        confirming = true
    }
    if (group != null) {
        if (editing) EditGroupDialog(group, { editing = false }, onEdit)
        if (adding && group.isMembershipEditable) {
            AddMembersScreen(group, allContacts, groupState.groups, { adding = false }, onAddMembers)
            return
        }
        if (confirming) ConfirmTone(pendingTone, { confirming = false }, onChangeRingtone)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                title = {
                    Text(group?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = { if (searching) closeSearch() else navController.popBackStack() }) {
                        Icon(
                            Icons.Default.ArrowBackIosNew,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (group != null) {
                        if (members.size > 10 || searching) {
                            IconButton(onClick = { if (searching) closeSearch() else searching = true }) {
                                Icon(Icons.Default.Search, stringResource(R.string.search_members))
                            }
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.action_settings)
                                )
                            }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.edit_group)) },
                                    onClick = {
                                        showMenu = false
                                        editing = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (group.deletesFromDevice) {
                                                stringResource(R.string.groups_delete_from_device)
                                            } else {
                                                stringResource(R.string.groups_delete)
                                            }
                                        )
                                    },
                                    enabled = group.canDelete,
                                    onClick = {
                                        showMenu = false
                                        showDeleteConfirmation = true
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (group == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.group_not_found))
            }
            return@Scaffold
        }

        val index = remember(members) { contactSearchIndex(members, emptyList()) }
        val matches = remember(index, query) { index.filter(query) }
        val addMembers: (() -> Unit)? = if (group.isMembershipEditable) ({ adding = true }) else null
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            val wide = maxWidth >= 640.dp
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (wide) {
                    RingtoneCard(group, pickRingtone, Modifier.weight(2f))
                }
                LazyColumn(
                    modifier = Modifier.weight(3f),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    if (!wide && !searching) {
                        item { RingtoneCard(group, pickRingtone, Modifier.fillMaxWidth()) }
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                pluralStringResource(R.plurals.group_member_count, members.size, members.size),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (addMembers != null) {
                                TextButton(onClick = addMembers) {
                                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.add_members))
                                }
                            }
                        }
                    }
                    if (searching) {
                        item {
                            SearchTextField(query, { query = it }, stringResource(R.string.search_members),
                                Modifier.padding(bottom = 12.dp))
                        }
                    }
                    if (matches.isEmpty()) {
                        item {
                            Text(
                                stringResource(if (members.isEmpty()) R.string.group_no_contacts else R.string.contacts_search_empty),
                                modifier = Modifier.padding(vertical = 24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    itemsIndexed(matches, key = { _, member -> member.id }) { index, member ->
                        ContactRow(member, first = index == 0, last = index == matches.lastIndex) {
                            navController.navigate(Screen.ContactDetails.createRoute(member.id))
                        }
                    }
                }
            }
        }
    }

    if (group != null && showDeleteConfirmation) {
        val confirmation = buildGroupDeletionConfirmation(group)
        DeleteGroupConfirmationDialog(
            title = stringResource(confirmation.titleResId),
            message = stringResource(confirmation.messageResId),
            confirmLabel = stringResource(confirmation.confirmLabelResId),
            onDismiss = { showDeleteConfirmation = false },
            onConfirm = {
                coroutineScope.launch {
                    val result = onDeleteGroup()
                    if (result.isSuccess) {
                        showDeleteConfirmation = false
                        navController.popBackStack()
                    }
                }
            }
        )
    }
}

@Composable
private fun RingtoneCard(group: Group, pickRingtone: () -> Unit, modifier: Modifier) {
    val fill = visibleGroupColor(group.color, MaterialTheme.colorScheme.surface)
    val content = readableContentColorFor(fill)
    val tone = group.ringtoneUri
    val action = if (tone == null) Modifier.clickable(role = Role.Button, onClick = pickRingtone) else Modifier
    Surface(
        modifier = modifier,
        color = fill,
        contentColor = content,
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().then(action).heightIn(min = 64.dp)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.LibraryMusic, null)
            Spacer(Modifier.width(12.dp))
            if (tone == null) {
                Text(
                    stringResource(R.string.groups_assign_ringtone),
                    modifier = Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.labelLarge
                )
            } else {
                Text(
                    ringtoneTitle(tone),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(
                    onClick = pickRingtone,
                    colors = ButtonDefaults.textButtonColors(contentColor = content)
                ) { Text(stringResource(R.string.change_tone)) }
                PreviewTone(tone)
            }
        }
    }
}

@Composable
fun DeleteGroupConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun DeviceSyncRingtoneConfirmationDialog(
    confirmation: DeviceSyncRingtoneConfirmation,
    onCancel: () -> Unit,
    onAccept: () -> Unit
) {
    val ringtoneCount = pluralStringResource(
        R.plurals.device_sync_ringtone_confirmation_ringtone_count,
        confirmation.ringtoneCount,
        confirmation.ringtoneCount
    )
    val contactCount = pluralStringResource(
        R.plurals.device_sync_ringtone_confirmation_contact_count,
        confirmation.contactCount,
        confirmation.contactCount
    )
    val groupCount = pluralStringResource(
        R.plurals.device_sync_ringtone_confirmation_group_count,
        confirmation.groupCount,
        confirmation.groupCount
    )

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.device_sync_ringtone_confirmation_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        R.string.device_sync_ringtone_confirmation_message,
                        ringtoneCount,
                        contactCount,
                        groupCount
                    )
                )
                Text(stringResource(R.string.device_sync_ringtone_confirmation_settings_hint))
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept) {
                Text(stringResource(R.string.action_accept))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
