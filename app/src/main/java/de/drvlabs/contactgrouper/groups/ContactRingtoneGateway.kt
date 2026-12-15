package de.drvlabs.contactgrouper.groups

import android.content.ContentResolver
import android.content.ContentValues
import android.provider.ContactsContract
import de.drvlabs.contactgrouper.contacts.queryContacts

interface ContactRingtoneGateway {
    suspend fun existingContactIds(contactIds: Set<Long>): Set<Long>
    suspend fun getCurrentRingtone(contactId: Long): String?
    suspend fun applyRingtone(contactId: Long, ringtoneUri: String?): Boolean
}

class AndroidContactRingtoneGateway(
    private val contentResolver: ContentResolver
) : ContactRingtoneGateway {

    override suspend fun existingContactIds(contactIds: Set<Long>): Set<Long> =
        contactIds.queryInBatches { ids ->
            contentResolver.queryContacts(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID),
                "${ContactsContract.Contacts._ID} IN (${ids.joinToString { "?" }})",
                ids.map(Long::toString).toTypedArray(),
                null
            ).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
            }
        }.toSet()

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

// A null ringtone means the system default. A failed read must never overwrite it.
private suspend fun ContactRingtoneGateway.readRingtone(contactId: Long) =
    providerCall("getCurrentRingtone", mapOf("contactId" to contactId)) {
        getCurrentRingtone(contactId)
    }

internal suspend fun ContactRingtoneGateway.restoreRingtone(
    state: ContactRingtoneState
): ContactRingtoneState? {
    val current = readRingtone(state.contactId).getOrElse { return null }
    // A newer choice in Android Contacts takes precedence over our saved original.
    if (current != state.lastAppliedRingtoneUri) return ContactRingtoneState(state.contactId, current)
    if (!applyRingtone(state.contactId, state.baselineRingtoneUri)) return null
    return ContactRingtoneState(state.contactId, state.baselineRingtoneUri)
}

internal suspend fun ContactRingtoneGateway.applyGroupRingtone(
    contactId: Long,
    groupId: Int,
    ringtoneUri: String,
    existingState: ContactRingtoneState?
): ContactRingtoneState? {
    val current = readRingtone(contactId).getOrElse { return null }
    val baseline = if (existingState?.lastAppliedGroupId != null &&
        current == existingState.lastAppliedRingtoneUri
    ) existingState.baselineRingtoneUri else current
    if (!applyRingtone(contactId, ringtoneUri)) return null
    return ContactRingtoneState(
        contactId = contactId,
        baselineRingtoneUri = baseline,
        lastAppliedGroupId = groupId,
        lastAppliedRingtoneUri = ringtoneUri
    )
}
