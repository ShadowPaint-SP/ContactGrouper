package de.drvlabs.contactgrouper.groups

import android.content.ContentUris
import android.content.ContentValues
import android.content.ContentResolver
import android.provider.ContactsContract
import android.provider.ContactsContract.Groups
import de.drvlabs.contactgrouper.contacts.queryContacts

data class ContactAccount(
    val rawContactId: Long,
    val accountName: String?,
    val accountType: String?,
    val dataSet: String?
)

class ContactAccountLookupCache {
    internal val accountsByContactId = mutableMapOf<Long, List<ContactAccount>>()
}

interface DeviceGroupWriteGateway {
    suspend fun findAccountForContact(
        contactId: Long,
        cache: ContactAccountLookupCache? = null
    ): ContactAccount?

    suspend fun ensureGroup(title: String, account: ContactAccount?): Long?

    suspend fun addContactToGroup(
        contactId: Long,
        group: Group,
        cache: ContactAccountLookupCache? = null
    ): Boolean

    suspend fun removeContactFromGroup(contactId: Long, deviceGroupId: Long): Boolean
    suspend fun renameGroup(id: Long, oldName: String, name: String): Boolean
    suspend fun deleteGroup(deviceGroupId: Long): Boolean
}

class ContactsContractDeviceGroupWriteGateway(
    private val contentResolver: ContentResolver
) : DeviceGroupWriteGateway {

    override suspend fun findAccountForContact(
        contactId: Long,
        cache: ContactAccountLookupCache?
    ): ContactAccount? {
        val rawContacts = queryRawContacts(contactId, cache)
        return rawContacts
            .sortedWith(
                compareByDescending<ContactAccount> { !it.accountType.isNullOrBlank() }
                    .thenByDescending { !it.accountName.isNullOrBlank() }
            )
            .firstOrNull()
    }

    override suspend fun ensureGroup(title: String, account: ContactAccount?): Long? {
        return providerCall("ensureGroup") {
            findExistingGroupId(title, account)?.let { return@providerCall it }

            val values = ContentValues().apply {
                put(ContactsContract.Groups.TITLE, title)
                put(ContactsContract.Groups.GROUP_VISIBLE, 1)
                account?.accountName?.let { put(ContactsContract.Groups.ACCOUNT_NAME, it) }
                account?.accountType?.let { put(ContactsContract.Groups.ACCOUNT_TYPE, it) }
                account?.dataSet?.let { put(ContactsContract.Groups.DATA_SET, it) }
            }

            val insertedUri = contentResolver.insert(ContactsContract.Groups.CONTENT_URI, values)
            insertedUri?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    override suspend fun addContactToGroup(
        contactId: Long,
        group: Group,
        cache: ContactAccountLookupCache?
    ): Boolean {
        val deviceGroupId = group.deviceGroupId ?: return false
        return providerCall(
            operation = "addContactToGroup",
            context = mapOf("contactId" to contactId, "deviceGroupId" to deviceGroupId)
        ) {
            if (membershipExists(contactId, deviceGroupId)) {
                return@providerCall true
            }

            val rawContacts = queryRawContacts(contactId, cache)
            val candidateRawContact = selectRawContactForGroup(rawContacts, group) ?: return@providerCall false

            val values = ContentValues().apply {
                put(ContactsContract.Data.RAW_CONTACT_ID, candidateRawContact.rawContactId)
                put(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE
                )
                put(
                    ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID,
                    deviceGroupId
                )
            }

            contentResolver.insert(ContactsContract.Data.CONTENT_URI, values) != null
        }.getOrDefault(false)
    }

    override suspend fun removeContactFromGroup(contactId: Long, deviceGroupId: Long): Boolean {
        return providerCall(
            operation = "removeContactFromGroup",
            context = mapOf(
                "contactId" to contactId,
                "deviceGroupId" to deviceGroupId
            )
        ) {
            val membershipRowIds = mutableListOf<Long>()
            contentResolver.queryContacts(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID),
                """
                ${ContactsContract.Data.MIMETYPE} = ? AND
                ${ContactsContract.Data.CONTACT_ID} = ? AND
                ${ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID} = ?
                """.trimIndent(),
                arrayOf(
                    ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE,
                    contactId.toString(),
                    deviceGroupId.toString()
                ),
                null
            ).use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.Data._ID)
                while (cursor.moveToNext()) {
                    membershipRowIds += cursor.getLong(idIndex)
                }
            }

            var removed = true
            membershipRowIds.forEach { rowId ->
                val rows = contentResolver.delete(
                    ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, rowId),
                    null,
                    null
                )
                if (rows == 0) removed = false
            }
            removed
        }.getOrDefault(false)
    }

    override suspend fun renameGroup(id: Long, oldName: String, name: String): Boolean =
        providerCall("renameGroup", mapOf("deviceGroupId" to id)) {
            contentResolver.update(
                ContentUris.withAppendedId(Groups.CONTENT_URI, id),
                ContentValues().apply { put(Groups.TITLE, name) },
                "${Groups.TITLE} = ? AND ${Groups.DELETED} = 0 AND ${Groups.GROUP_IS_READ_ONLY} = 0",
                arrayOf(oldName)
            ) == 1
        }.getOrDefault(false)

    override suspend fun deleteGroup(deviceGroupId: Long): Boolean {
        return providerCall(
            operation = "deleteGroup",
            context = mapOf("deviceGroupId" to deviceGroupId)
        ) {
            val rows = contentResolver.delete(
                ContentUris.withAppendedId(ContactsContract.Groups.CONTENT_URI, deviceGroupId),
                null,
                null
            )
            rows > 0
        }.getOrDefault(false)
    }

    private fun queryRawContacts(
        contactId: Long,
        cache: ContactAccountLookupCache?
    ): List<ContactAccount> {
        cache?.accountsByContactId?.get(contactId)?.let { return it }

        val accounts = mutableListOf<ContactAccount>()
        contentResolver.queryContacts(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(
                ContactsContract.RawContacts._ID,
                ContactsContract.RawContacts.ACCOUNT_NAME,
                ContactsContract.RawContacts.ACCOUNT_TYPE,
                ContactsContract.RawContacts.DATA_SET
            ),
            "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
            arrayOf(contactId.toString()),
            null
        ).use { cursor ->
            val rawContactIdIndex = cursor.getColumnIndexOrThrow(ContactsContract.RawContacts._ID)
            val accountNameIndex =
                cursor.getColumnIndexOrThrow(ContactsContract.RawContacts.ACCOUNT_NAME)
            val accountTypeIndex =
                cursor.getColumnIndexOrThrow(ContactsContract.RawContacts.ACCOUNT_TYPE)
            val dataSetIndex =
                cursor.getColumnIndexOrThrow(ContactsContract.RawContacts.DATA_SET)

            while (cursor.moveToNext()) {
                accounts += ContactAccount(
                    rawContactId = cursor.getLong(rawContactIdIndex),
                    accountName = cursor.getString(accountNameIndex),
                    accountType = cursor.getString(accountTypeIndex),
                    dataSet = cursor.getString(dataSetIndex)
                )
            }
        }
        cache?.accountsByContactId?.put(contactId, accounts)
        return accounts
    }

    private fun membershipExists(contactId: Long, deviceGroupId: Long): Boolean {
        return contentResolver.queryContacts(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID),
            """
            ${ContactsContract.Data.MIMETYPE} = ? AND
            ${ContactsContract.Data.CONTACT_ID} = ? AND
            ${ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID} = ?
            """.trimIndent(),
            arrayOf(
                ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE,
                contactId.toString(),
                deviceGroupId.toString()
            ),
            null
        ).use { cursor ->
            cursor.moveToFirst()
        }
    }

    private fun findExistingGroupId(title: String, account: ContactAccount?): Long? {
        val selectionParts = mutableListOf(
            "${ContactsContract.Groups.TITLE} = ?",
            "${ContactsContract.Groups.DELETED} = 0"
        )
        val selectionArgs = mutableListOf(title)

        if (account?.accountName == null) {
            selectionParts += "${ContactsContract.Groups.ACCOUNT_NAME} IS NULL"
        } else {
            selectionParts += "${ContactsContract.Groups.ACCOUNT_NAME} = ?"
            selectionArgs += account.accountName
        }

        if (account?.accountType == null) {
            selectionParts += "${ContactsContract.Groups.ACCOUNT_TYPE} IS NULL"
        } else {
            selectionParts += "${ContactsContract.Groups.ACCOUNT_TYPE} = ?"
            selectionArgs += account.accountType
        }

        if (account?.dataSet == null) {
            selectionParts += "${ContactsContract.Groups.DATA_SET} IS NULL"
        } else {
            selectionParts += "${ContactsContract.Groups.DATA_SET} = ?"
            selectionArgs += account.dataSet
        }

        return contentResolver.queryContacts(
            ContactsContract.Groups.CONTENT_URI,
            arrayOf(ContactsContract.Groups._ID),
            selectionParts.joinToString(" AND "),
            selectionArgs.toTypedArray(),
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.Groups._ID))
            } else {
                null
            }
        }
    }
}

internal fun selectRawContactForGroup(
    rawContacts: List<ContactAccount>,
    group: Group
): ContactAccount? {
    val hasScopedAccount = normalizeAccountComponent(group.accountName) != null ||
        normalizeAccountComponent(group.accountType) != null ||
        normalizeAccountComponent(group.dataSet) != null

    return if (hasScopedAccount) {
        rawContacts.firstOrNull { rawContact -> matchesGroupAccount(rawContact, group) }
    } else {
        rawContacts.firstOrNull()
    }
}

internal fun matchesGroupAccount(
    rawContact: ContactAccount,
    group: Group
): Boolean {
    return normalizeAccountComponent(rawContact.accountName) == normalizeAccountComponent(group.accountName) &&
        normalizeAccountComponent(rawContact.accountType) == normalizeAccountComponent(group.accountType) &&
        normalizeAccountComponent(rawContact.dataSet) == normalizeAccountComponent(group.dataSet)
}

private fun normalizeAccountComponent(value: String?): String? {
    return value?.takeUnless { it.isBlank() }
}
