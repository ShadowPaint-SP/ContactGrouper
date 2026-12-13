package de.drvlabs.contactgrouper.contacts

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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

internal enum class ContactFilter(@StringRes val label: Int) {
    All(R.string.filter_all),
    Grouped(R.string.filter_grouped),
    Ungrouped(R.string.ungrouped);

    fun matches(contact: Contact): Boolean = when (this) {
        All -> true
        Grouped -> contact.groupIds.isNotEmpty()
        Ungrouped -> contact.groupIds.isEmpty()
    }
}

@Composable
internal fun ContactFilterButton(
    filter: ContactFilter,
    contacts: List<Contact>,
    onSelect: (ContactFilter) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val current = stringResource(filter.label)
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
            ContactFilter.entries.forEach { value ->
                val count = when (value) {
                    ContactFilter.All -> contacts.size
                    ContactFilter.Grouped -> contacts.size - ungrouped
                    ContactFilter.Ungrouped -> ungrouped
                }
                val checked = filter == value
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = checked },
                    text = { Text(stringResource(value.label), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        if (checked) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    trailingIcon = { Text(count.toString()) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    }
                )
            }
        }
    }
}
