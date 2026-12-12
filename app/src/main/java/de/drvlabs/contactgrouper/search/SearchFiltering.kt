package de.drvlabs.contactgrouper.search

import de.drvlabs.contactgrouper.contacts.Contact
import de.drvlabs.contactgrouper.groups.Group
import java.text.Normalizer

// Delay normalization until the first search, then reuse it for subsequent keystrokes.
internal class SearchIndex<T>(private val items: List<T>, fields: (T) -> List<String>) {
    private val values by lazy {
        items.map { item ->
            buildList {
                fields(item).forEach { field ->
                    val normalized = field.normalizeForSearch()
                    add(normalized)
                    if (' ' in normalized) add(normalized.replace(" ", ""))
                }
            }
        }
    }

    fun filter(query: String): List<T> {
        val normalized = query.normalizeForSearch()
        if (normalized.isEmpty()) return items
        val terms = normalized.split(' ')
        return items.filterIndexed { index, _ ->
            terms.all { term -> values[index].any { term in it } }
        }
    }
}

internal fun contactSearchIndex(contacts: List<Contact>, groups: List<Group>): SearchIndex<Contact> {
    val groupsById = groups.associateBy(Group::id)
    return SearchIndex(contacts) { contact ->
        buildList {
            add(contact.displayName)
            contact.nickname?.let(::add)
            contact.phoneNumbers.mapTo(this) { it.value }
            contact.emails.mapTo(this) { it.value }
            contact.groupIds.mapNotNullTo(this) { groupsById[it]?.name }
        }
    }
}

internal fun groupSearchIndex(groups: List<Group>, contacts: List<Contact>): SearchIndex<Group> {
    val members by lazy {
        buildMap<Int, MutableList<Contact>> {
            contacts.forEach { contact ->
                contact.groupIds.forEach { id -> getOrPut(id) { mutableListOf() }.add(contact) }
            }
        }
    }
    return SearchIndex(groups) { group ->
        buildList {
            add(group.name)
            members[group.id]?.forEach { contact ->
                add(contact.displayName)
                contact.nickname?.let(::add)
            }
        }
    }
}

private val accents = Regex("\\p{Mn}+")
private val separators = Regex("[^\\p{L}\\p{Nd}]+")

private fun String.normalizeForSearch(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
    .lowercase()
    .replace("ß", "ss")
    .replace(accents, "")
    .replace(separators, " ")
    .trim()
