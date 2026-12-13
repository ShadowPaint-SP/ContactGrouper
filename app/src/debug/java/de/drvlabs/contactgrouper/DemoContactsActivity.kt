package de.drvlabs.contactgrouper

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DemoContactsActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var seedButton: Button
    private val permissions = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
    private val requestContacts = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasContactsPermission()) seed() else status.text = getString(R.string.demo_permission)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply {
            text = getString(R.string.demo_intro)
        }
        seedButton = Button(this).apply {
            text = getString(R.string.demo_seed)
            setOnClickListener {
                if (hasContactsPermission()) seed() else requestContacts.launch(permissions)
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding * 2, padding, padding)
            addView(status)
            addView(seedButton)
            addView(Button(context).apply {
                text = getString(R.string.demo_open)
                setOnClickListener {
                    startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    finish()
                }
            })
        })
    }

    private fun hasContactsPermission() =
        permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun seed() {
        seedButton.isEnabled = false
        lifecycleScope.launch {
            status.text = try {
                val count = withContext(Dispatchers.IO) { seedContacts() }
                if (count == 0) {
                    getString(R.string.demo_exists)
                } else {
                    resources.getQuantityString(R.plurals.demo_added, count, count)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("DemoContacts", "Could not seed contacts", e)
                getString(R.string.demo_error, e.message.orEmpty())
            } finally {
                seedButton.isEnabled = true
            }
        }
    }

    private fun seedContacts(): Int {
        val existing = contentResolver.query(
            Data.CONTENT_URI, arrayOf(Note.NOTE),
            "${Data.MIMETYPE} = ? AND ${Note.NOTE} LIKE ?",
            arrayOf(Note.CONTENT_ITEM_TYPE, "$marker%"), null
        )!!.use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        val missing = contacts.filter { (name, _) -> "$marker$name" !in existing }
        if (missing.isEmpty()) return 0

        val groups = missing.flatMap { it.second }.distinct().associateWith { title ->
            contentResolver.query(
                Groups.CONTENT_URI, arrayOf(Groups._ID),
                "${Groups.NOTES} = ? AND ${Groups.DELETED} = 0",
                arrayOf("$marker$title"), null
            )!!.use { if (it.moveToFirst()) it.getLong(0) else null }
                ?: ContentUris.parseId(checkNotNull(contentResolver.insert(Groups.CONTENT_URI, ContentValues().apply {
                    put(Groups.TITLE, title)
                    put(Groups.NOTES, "$marker$title")
                    put(Groups.GROUP_VISIBLE, 1)
                })))
        }
        val batch = mutableListOf<ContentProviderOperation>()
        for ((name, memberships) in missing) {
            val rawContactIndex = batch.size
            batch += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, null)
                .withValue(RawContacts.ACCOUNT_NAME, null)
                .build()

            fun addData(mimeType: String, column: String, value: Any) {
                batch += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, rawContactIndex)
                    .withValue(Data.MIMETYPE, mimeType)
                    .withValue(column, value)
                    .build()
            }
            addData(StructuredName.CONTENT_ITEM_TYPE, StructuredName.DISPLAY_NAME, name)
            addData(Note.CONTENT_ITEM_TYPE, Note.NOTE, "$marker$name")
            addData(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, "+1 415 555 01%02d".format(contacts.indexOfFirst { it.first == name }))
            for (group in memberships) {
                addData(GroupMembership.CONTENT_ITEM_TYPE, GroupMembership.GROUP_ROW_ID, groups.getValue(group))
            }
        }
        contentResolver.applyBatch(ContactsContract.AUTHORITY, ArrayList(batch))
        return missing.size
    }

    private companion object {
        const val marker = "Contact Grouper Demo: "
        val contacts = listOf(
            "Alex Weber" to listOf("Demo Family"),
            "Amira Santos" to listOf("Demo Work", "Demo Friends"),
            "Ben Weber" to listOf("Demo Family", "Demo Hiking"),
            "Clara Fischer" to listOf("Demo Friends"),
            "David Park" to listOf("Demo Work"),
            "Elena Weber" to listOf("Demo Family"),
            "Felix Chen" to listOf("Demo Friends", "Demo Hiking"),
            "Ida Novak" to listOf("Demo Work", "Demo Hiking"),
            "Jonas Weber" to listOf("Demo Family"),
            "Lina Park" to listOf("Demo Work"),
            "Mika Bauer" to listOf("Demo Hiking"),
            "Noah Weber" to listOf("Demo Family"),
            "Sophie Weber" to listOf("Demo Family", "Demo Hiking"),
            "Uma Costa" to emptyList(),
            "Vera Martin" to emptyList(),
            "Yuki Sato" to emptyList()
        )
    }
}
