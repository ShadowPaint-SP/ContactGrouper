package de.drvlabs.contactgrouper.groups

import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RoomDeviceSyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, GroupDatabase::class.java).build()
    private var title = "Family"
    private val renameStarted = CompletableDeferred<Unit>()
    private val finishRename = CompletableDeferred<Unit>()
    private val writes = mutableListOf<Long>()
    private var afterWrite: suspend () -> Unit = {}

    private val source = object : DeviceGroupSource {
        override suspend fun loadSnapshot() = DeviceGroupSnapshot(
            listOf(DeviceGroupRecord(7, title, null, null, null, false, true)),
            listOf(DeviceGroupMembershipRecord(7, 10), DeviceGroupMembershipRecord(7, 11))
        )
    }

    private val ringtones = object : ContactRingtoneGateway {
        override suspend fun existingContactIds(contactIds: Set<Long>) = contactIds
        override suspend fun getCurrentRingtone(contactId: Long) = "original"

        override suspend fun applyRingtone(contactId: Long, ringtoneUri: String?): Boolean {
            writes += contactId
            afterWrite()
            return true
        }
    }

    private val groups = object : DeviceGroupWriteGateway by
        ContactsContractDeviceGroupWriteGateway(context.contentResolver) {
        override suspend fun renameGroup(id: Long, oldName: String, name: String): Boolean {
            renameStarted.complete(Unit)
            finishRename.await()
            title = name
            return true
        }
    }

    private val repository = RoomGroupsRepository(db, ringtones, groups)

    @Before
    fun seedGroup() = runBlocking {
        db.groupDao.insertGroup(
            Group(1, title, Color.Red, Uri.parse("content://tones/1"), GroupSyncSource.DEVICE, 7)
        )
        Unit
    }

    @After
    fun close() = db.close()

    @Test
    fun syncWaitsForRenameBeforeReadingDeviceGroups() = runBlocking {
        withTimeout(5_000) {
            val edit = async { repository.editGroup(1, "Friends", Color.Red) }
            renameStarted.await()
            val sync = async(start = CoroutineStart.UNDISPATCHED) {
                repository.syncDeviceGroups(source) { DeviceSyncRingtoneMode.RequireConfirmation }
            }
            finishRename.complete(Unit)
            assertEquals(GroupMutationResult.Success, edit.await())
            assertEquals(GroupMutationResult.Success, sync.await())
            assertEquals("Friends", repository.getGroup(1)?.name)
        }
    }

    @Test
    fun cancellationSavesTheWrittenContactsOriginalAndStopsBeforeTheNextContact() = runBlocking {
        val sync = launch(start = CoroutineStart.LAZY) {
            repository.syncDeviceGroups(source) { DeviceSyncRingtoneMode.ApplyImmediately }
        }
        afterWrite = {
            sync.cancel()
            yield()
        }
        sync.join()

        val state = db.contactRingtoneStateDao.getAppliedStates().single()
        assertEquals(listOf(state.contactId), writes)
        assertEquals("original", state.baselineRingtoneUri)
    }
}
