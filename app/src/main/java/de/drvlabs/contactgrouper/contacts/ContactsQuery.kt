package de.drvlabs.contactgrouper.contacts

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri

// A missing cursor means the provider failed. Only a valid, empty cursor means no rows.
internal fun ContentResolver.queryContacts(
    uri: Uri,
    projection: Array<String>,
    selection: String?,
    selectionArgs: Array<String>?,
    sortOrder: String?
): Cursor = checkNotNull(query(uri, projection, selection, selectionArgs, sortOrder)) {
    "Contacts provider returned no cursor for $uri"
}
