package de.drvlabs.contactgrouper.groups

import androidx.activity.compose.BackHandler
import android.media.RingtoneManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import de.drvlabs.contactgrouper.R
import de.drvlabs.contactgrouper.contacts.Contact
import de.drvlabs.contactgrouper.search.SearchTextField
import de.drvlabs.contactgrouper.search.contactSearchIndex
import de.drvlabs.contactgrouper.ui.theme.readableContentColorFor
import de.drvlabs.contactgrouper.ui.theme.visibleGroupColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val defaultGroupColor = Color(0xFFA8C9FF)
private val palette = listOf(
    defaultGroupColor to R.string.sky,
    Color(0xFFCAB6FF) to R.string.lilac,
    Color(0xFFFFB4CA) to R.string.rose,
    Color(0xFFFFC499) to R.string.peach,
    Color(0xFFF9DF87) to R.string.honey,
    Color(0xFF91DEBF) to R.string.mint
)

@Composable
internal fun GroupColors(selected: Color, choose: (Color) -> Unit) {
    Text(stringResource(R.string.group_color), style = MaterialTheme.typography.labelLarge)
    FlowRow(Modifier.selectableGroup()) {
        for ((color, label) in palette) {
            val name = stringResource(label)
            val fill = remember(color) { visibleGroupColor(color) }
            Box(
                Modifier.size(48.dp).semantics { contentDescription = name }
                    .selectable(selected == color, role = Role.RadioButton) { choose(color) }
                    .padding(5.dp).background(fill, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected == color) Icon(Icons.Default.Check, null, tint = readableContentColorFor(fill))
            }
        }
    }
}

@Composable
private fun SaveDialog(
    title: String,
    confirm: String,
    enabled: Boolean,
    dismiss: () -> Unit,
    save: suspend () -> GroupMutationResult,
    body: @Composable ColumnScope.() -> Unit
) {
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                body()
            }
        },
        confirmButton = {
            TextButton(enabled = enabled && !saving, onClick = {
                saving = true
                scope.launch {
                    try {
                        val result = save()
                        if (result.isSuccess) dismiss() else error = result.userMessageResId()
                    } finally {
                        saving = false
                    }
                }
            }) { Text(confirm) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = dismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
internal fun EditGroupDialog(
    group: Group,
    dismiss: () -> Unit,
    save: suspend (String, Color) -> GroupMutationResult
) {
    var name by rememberSaveable(group.name) { mutableStateOf(group.name) }
    var color by rememberSaveable(group.id) { mutableIntStateOf(group.color.toArgb()) }
    SaveDialog(
        stringResource(R.string.edit_group), stringResource(R.string.action_save),
        name.isNotBlank() && (name.trim() != group.name || Color(color) != group.color),
        dismiss, { save(name, Color(color)) }
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, enabled = !group.isReadOnly, singleLine = true,
                label = { Text(stringResource(R.string.groups_name_label)) })
            if (group.deviceGroupId != null && !group.isReadOnly) Text(stringResource(R.string.rename_device))
            GroupColors(Color(color)) { color = it.toArgb() }
        }
    }
}

@Composable
internal fun AddMembersScreen(
    group: Group,
    contacts: List<Contact>,
    groups: List<Group>,
    dismiss: () -> Unit,
    save: suspend (Set<Long>) -> GroupMutationResult
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    val available = remember(contacts, group.id) { contacts.filter { group.id !in it.groupIds } }
    val ids = remember(available) { available.mapTo(mutableSetOf(), Contact::id) }
    val chosen = selected intersect ids
    val index = remember(available, groups) { contactSearchIndex(available, groups) }
    val matches = remember(index, query) { index.filter(query) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    BackHandler { if (!saving) dismiss() }
    Column(
        Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = !saving, onClick = dismiss) { Text(stringResource(R.string.action_cancel)) }
            Button(enabled = chosen.isNotEmpty() && !saving, onClick = {
                saving = true
                scope.launch {
                    try {
                        val result = save(chosen)
                        if (result.isSuccess) dismiss() else error = result.userMessageResId()
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(R.string.add_count, chosen.size)) }
        }
        Text(group.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        if (available.isEmpty()) {
            Text(stringResource(R.string.no_more_members))
        } else {
            SearchTextField(query, { query = it }, stringResource(R.string.contacts_search_label))
            if (matches.isEmpty()) Text(stringResource(R.string.contacts_search_empty))
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(matches, key = Contact::id) { contact ->
                    val checked = contact.id in chosen
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .toggleable(checked, enabled = !saving, role = Role.Checkbox) {
                                selected = if (it) chosen + contact.id else chosen - contact.id
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked, null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(contact.displayName)
                            (contact.phoneNumbers.firstOrNull() ?: contact.emails.firstOrNull())?.let {
                                Text(it.value, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConfirmTone(uri: Uri?, dismiss: () -> Unit, save: suspend (Uri?) -> GroupMutationResult) {
    SaveDialog(
        stringResource(R.string.groups_change_ringtone), stringResource(R.string.action_save),
        true, dismiss, { save(uri) }
    ) {
        if (uri == null) Text(stringResource(R.string.clear_tone))
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ringtoneTitle(uri), Modifier.weight(1f))
            PreviewTone(uri)
        }
    }
}

@Composable
internal fun PreviewTone(uri: Uri) {
    val context = LocalContext.current
    var playing by remember(uri) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { playing = false }
    if (playing) {
        LaunchedEffect(uri) {
            try {
                val tone = withContext(Dispatchers.IO) { RingtoneManager.getRingtone(context, uri) }
                    ?: error("No ringtone")
                try {
                    tone.play()
                    delay(5_000)
                } finally {
                    tone.stop()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                Toast.makeText(context, R.string.ringtone_unavailable, Toast.LENGTH_SHORT).show()
            } finally {
                playing = false
            }
        }
    }
    IconButton(onClick = { playing = !playing }) {
        Icon(
            if (playing) Icons.Default.Stop else Icons.Default.PlayArrow,
            stringResource(if (playing) R.string.stop_preview else R.string.play_preview)
        )
    }
}
