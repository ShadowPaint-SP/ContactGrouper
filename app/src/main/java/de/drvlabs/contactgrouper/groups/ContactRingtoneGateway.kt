package de.drvlabs.contactgrouper.groups

import android.content.ContentResolver
import android.content.ContentValues
import android.provider.ContactsContract
import de.drvlabs.contactgrouper.contacts.queryContacts

interface ContactRingtoneGateway {
    suspend fun getCurrentRingtone(contactId: Long): String?
    suspend fun applyRingtone(contactId: Long, ringtoneUri: String?): Boolean
}

class AndroidContactRingtoneGateway(
    private val contentResolver: ContentResolver
) : ContactRingtoneGateway {

    override suspend fun getCurrentRingtone(contactId: Long): String? {
        return contentResolver.queryContacts(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts.CUSTOM_RINGTONE),
            "${ContactsContract.Contacts._ID} = ?",
            arrayOf(contactId.toString()),
            null
        ).use { cursor ->
            check(cursor.moveToFirst()) { "Contact missing while reading original ringtone" }
            cursor.getString(0)
        }
    }

    override suspend fun applyRingtone(contactId: Long, ringtoneUri: String?): Boolean {
        val values = ContentValues().apply {
            if (ringtoneUri == null) {
                putNull(ContactsContract.Contacts.CUSTOM_RINGTONE)
            } else {
                put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri)
            }
        }

        return providerCall(
            operation = "applyRingtone",
            context = mapOf("contactId" to contactId)
        ) {
            contentResolver.update(
                ContactsContract.Contacts.CONTENT_URI,
                values,
                "${ContactsContract.Contacts._ID} = ?",
                arrayOf(contactId.toString())
            ) > 0
        }.getOrDefault(false)
    }
}

// A successful null read means the contact originally used the system default.
// If we cannot read the original, skip this contact so we can still restore it later.
internal suspend fun ContactRingtoneGateway.applyGroupRingtone(
    contactId: Long,
    groupId: Int,
    ringtoneUri: String,
    existingState: ContactRingtoneState?
): ContactRingtoneState? {
    val baseline = if (existingState?.lastAppliedGroupId == null) {
        providerCall("getCurrentRingtone", mapOf("contactId" to contactId)) {
            getCurrentRingtone(contactId)
        }.getOrElse { return null }
    } else {
        existingState.baselineRingtoneUri
    }
    if (!applyRingtone(contactId, ringtoneUri)) return null
    return ContactRingtoneState(
        contactId = contactId,
        baselineRingtoneUri = baseline,
        lastAppliedGroupId = groupId,
        lastAppliedRingtoneUri = ringtoneUri
    )
}
