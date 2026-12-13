package de.drvlabs.contactgrouper.search

import de.drvlabs.contactgrouper.contacts.Contact
import de.drvlabs.contactgrouper.groups.Group
import java.text.Normalizer

// Delay normalization until the first search, then reuse it for subsequent keystrokes.
internal class SearchIndex<T>(
    private val items: List<T>,
    private val relatedMatch: ((String) -> (T) -> Boolean)? = null,
    fields: (T) -> List<String>
) {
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
        val matchesRelated = relatedMatch?.invoke(normalized)
        return items.filterIndexed { index, item ->
            matchesRelated?.invoke(item) == true ||
                terms.all { term -> values[index].any { term in it } }
        }
    }
}

internal fun contactSearchIndex(contacts: List<Contact>, groups: List<Group>): SearchIndex<Contact> {
    val names by lazy { groups.associate { it.id to it.name.normalizeForSearch() } }

    fun matchingMembers(query: String): (Contact) -> Boolean {
        val maxLength = names.values.maxOfOrNull(String::length) ?: 0
        if (query.length !in 4..maxLength) return { false }
        val variants = transpositions(query)
        val ids = names.filterValues { name -> variants.any { it in name } }.keys
        return { contact -> contact.groupIds.any { it in ids } }
    }

    return SearchIndex(contacts, relatedMatch = ::matchingMembers) { contact ->
        buildList {
            add(contact.displayName)
            contact.nickname?.let(::add)
            contact.phoneNumbers.mapTo(this) { it.value }
            contact.emails.mapTo(this) { it.value }
            contact.groupIds.mapNotNullTo(this) { names[it] }
        }
    }
}

// Tolerate one swapped pair in a group name without loosening phone or email matches.
private fun transpositions(query: String): List<String> = buildList {
    for (word in searchWords.findAll(query)) {
        for (i in word.range.first until word.range.last) {
            if (query[i] == query[i + 1]) continue
            add(query.replaceRange(i, i + 2, "${query[i + 1]}${query[i]}"))
        }
    }
}

private val searchWords = Regex("\\p{L}{4,}")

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
