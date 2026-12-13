package de.drvlabs.contactgrouper.contacts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.drvlabs.contactgrouper.R
import de.drvlabs.contactgrouper.groups.Group
import java.io.Serializable

internal sealed interface ContactFilter : Serializable {
    data object All : ContactFilter
    data object Grouped : ContactFilter
    data object Ungrouped : ContactFilter
    data class InGroup(val id: Int) : ContactFilter

    fun matches(contact: Contact): Boolean = when (this) {
        All -> true
        Grouped -> contact.groupIds.isNotEmpty()
        Ungrouped -> contact.groupIds.isEmpty()
        is InGroup -> id in contact.groupIds
    }

    @Composable
    fun searchLabel(groups: List<Group>): String = when (this) {
        All -> stringResource(R.string.contacts_search_label)
        Grouped -> stringResource(R.string.filter_grouped)
        Ungrouped -> stringResource(R.string.ungrouped)
        is InGroup -> stringResource(R.string.search_in_group, groups.first { it.id == id }.name)
    }
}

@Composable
internal fun ContactFilterButton(
    filter: ContactFilter,
    contacts: List<Contact>,
    groups: List<Group>,
    onSelect: (ContactFilter) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val current = if (filter == ContactFilter.All) stringResource(R.string.filter_all) else filter.searchLabel(groups)
    Box(Modifier.padding(top = 6.dp)) {
        IconButton(
            onClick = {
                focus.clearFocus()
                expanded = true
            },
            modifier = Modifier.size(48.dp).semantics { stateDescription = current },
            colors = if (filter == ContactFilter.All) IconButtonDefaults.iconButtonColors()
                else IconButtonDefaults.filledIconButtonColors()
        ) {
            Icon(Icons.Default.FilterList, stringResource(R.string.filter_contacts))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 240.dp, max = 320.dp)
        ) {
            val ungrouped = remember(contacts) { contacts.count { it.groupIds.isEmpty() } }
            val counts = remember(contacts) {
                buildMap<Int, Int> {
                    for (contact in contacts) {
                        for (id in contact.groupIds) put(id, getOrDefault(id, 0) + 1)
                    }
                }
            }

            @Composable
            fun option(value: ContactFilter, name: String, count: Int, group: Group? = null) {
                val checked = filter == value
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = checked },
                    text = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        if (checked) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                        else if (group != null) Box(Modifier.size(12.dp).background(group.color, CircleShape))
                    },
                    trailingIcon = { Text(count.toString()) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    }
                )
            }

            option(ContactFilter.All, stringResource(R.string.filter_all), contacts.size)
            option(ContactFilter.Grouped, stringResource(R.string.filter_grouped), contacts.size - ungrouped)
            option(ContactFilter.Ungrouped, stringResource(R.string.ungrouped), ungrouped)
            if (groups.isNotEmpty()) HorizontalDivider()
            groups.forEach { group ->
                option(ContactFilter.InGroup(group.id), group.name, counts[group.id] ?: 0, group)
            }
        }
    }
}
