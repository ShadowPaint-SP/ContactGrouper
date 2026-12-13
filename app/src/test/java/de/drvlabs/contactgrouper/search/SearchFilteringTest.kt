package de.drvlabs.contactgrouper.search

import androidx.compose.ui.graphics.Color
import de.drvlabs.contactgrouper.contacts.Contact
import de.drvlabs.contactgrouper.contacts.ContactDataItem
import de.drvlabs.contactgrouper.groups.Group
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFilteringTest {

    @Test
    fun `blank contact query keeps original contacts`() {
        val contacts = listOf(
            contact(id = 1L, displayName = "Alex Kim"),
            contact(id = 2L, displayName = "Jordan Lee")
        )

        val filtered = contactSearchIndex(contacts, emptyList()).filter("   ")

        assertEquals(contacts, filtered)
    }

    @Test
    fun `contacts match display name nickname phone email and group name`() {
        val family = group(id = 10, name = "Family")
        val work = group(id = 20, name = "Work")
        val contacts = listOf(
            contact(
                id = 1L,
                displayName = "Alex Kim",
                nickname = "AK",
                phoneNumbers = listOf(ContactDataItem("+1 (555) 010-2222", typeConstant = 0)),
                emails = listOf(ContactDataItem("alex.kim@example.com", typeConstant = 0)),
                groupIds = listOf(family.id)
            ),
            contact(
                id = 2L,
                displayName = "Jordan Lee",
                nickname = "Jay",
                phoneNumbers = listOf(ContactDataItem("030 987654", typeConstant = 0)),
                emails = listOf(ContactDataItem("jordan@work.test", typeConstant = 0)),
                groupIds = listOf(work.id)
            )
        )
        val index = contactSearchIndex(contacts, listOf(family, work))

        assertEquals(listOf(1L), index.filter("alex").contactIds())
        assertEquals(listOf(1L), index.filter("ak").contactIds())
        assertEquals(
            listOf(1L),
            index.filter("5550102222").contactIds()
        )
        assertEquals(
            listOf(1L),
            index.filter("alex@example").contactIds()
        )
        assertEquals(listOf(1L), index.filter("family").contactIds())
    }

    @Test
    fun `partial group names include all matching members once even with a swapped letter pair`() {
        val groups = listOf(group(1, "Demo Family"), group(2, "Demo Friends"), group(3, "Demo Work"))
        val index = contactSearchIndex(
            listOf(
                contact(1, "Alex", groupIds = listOf(1)),
                contact(2, "Ben", groupIds = listOf(1, 2)),
                contact(3, "Clara", groupIds = listOf(2)),
                contact(4, "David", groupIds = listOf(3)),
                contact(5, "Elena")
            ),
            groups
        )

        assertEquals(listOf(1L, 2L, 3L), index.filter("Demo F").contactIds())
        assertEquals(listOf(1L, 2L, 3L), index.filter("Deom F").contactIds())
        assertEquals(listOf(2L, 3L), index.filter("Demo Fri").contactIds())
    }

    @Test
    fun `contact query terms can match across indexed fields`() {
        val family = group(id = 10, name = "Family")
        val contacts = listOf(
            contact(id = 1L, displayName = "Alex Kim", groupIds = listOf(family.id)),
            contact(id = 2L, displayName = "Alex Lee")
        )

        val filtered = contactSearchIndex(contacts, listOf(family)).filter("alex family")

        assertEquals(listOf(1L), filtered.contactIds())
    }

    @Test
    fun `blank group query keeps original groups`() {
        val groups = listOf(
            group(id = 1, name = "Family"),
            group(id = 2, name = "Work")
        )

        val filtered = groupSearchIndex(groups, emptyList()).filter("")

        assertEquals(groups, filtered)
    }

    @Test
    fun `groups match group name and loaded member names`() {
        val family = group(id = 1, name = "Family")
        val work = group(id = 2, name = "Work")
        val cycling = group(id = 3, name = "Cycling")
        val contacts = listOf(
            contact(id = 10L, displayName = "Mia Wong", nickname = "Cycler", groupIds = listOf(cycling.id)),
            contact(id = 20L, displayName = "Jordan Lee", groupIds = listOf(work.id))
        )
        val index = groupSearchIndex(listOf(family, work, cycling), contacts)

        assertEquals(listOf(work.id), index.filter("work").groupIds())
        assertEquals(
            listOf(work.id),
            index.filter("jordan").groupIds()
        )
        assertEquals(
            listOf(cycling.id),
            index.filter("cycler").groupIds()
        )
        assertEquals(emptyList<Int>(), index.filter("sam").groupIds())
    }

    @Test
    fun `German names match without accents and with either spelling of sharp s`() {
        val contacts = listOf(contact(1L, "Jörg Weiß"), contact(2L, "Martin Weiss"))
        val index = contactSearchIndex(contacts, emptyList())

        assertEquals(listOf(1L), index.filter("jorg weiss").contactIds())
        assertEquals(listOf(1L, 2L), index.filter("Weiß").contactIds())
    }

    private fun contact(
        id: Long,
        displayName: String,
        nickname: String? = null,
        phoneNumbers: List<ContactDataItem> = emptyList(),
        emails: List<ContactDataItem> = emptyList(),
        groupIds: List<Int> = emptyList()
    ): Contact {
        return Contact(
            id = id,
            displayName = displayName,
            photoUri = null,
            thumbnailUri = null,
            customRingtone = null,
            nickname = nickname,
            phoneNumbers = phoneNumbers,
            emails = emails,
            groupIds = groupIds
        )
    }

    private fun group(id: Int, name: String): Group {
        return Group(
            id = id,
            name = name,
            color = Color.Red
        )
    }

    private fun List<Contact>.contactIds(): List<Long> = map(Contact::id)

    private fun List<Group>.groupIds(): List<Int> = map(Group::id)
}
