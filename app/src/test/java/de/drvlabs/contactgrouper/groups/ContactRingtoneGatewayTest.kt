package de.drvlabs.contactgrouper.groups

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactRingtoneGatewayTest {
    @Test
    fun `missing contact is skipped while default and custom ringtones can be restored`() = runBlocking {
        val writes = mutableListOf<Long>()
        val gateway = object : ContactRingtoneGateway {
            override suspend fun getCurrentRingtone(contactId: Long): String? = when (contactId) {
                1L -> error("contact disappeared")
                2L -> null
                else -> "original"
            }

            override suspend fun applyRingtone(contactId: Long, ringtoneUri: String?): Boolean {
                writes += contactId
                return true
            }
        }

        val states = (1L..3L).map { id ->
            gateway.applyGroupRingtone(id, groupId = 7, ringtoneUri = "family", existingState = null)
        }

        assertEquals(listOf(2L, 3L), writes)
        assertNull(states[0])
        assertEquals(ContactRingtoneState(2L, null, 7, "family"), states[1])
        assertEquals(ContactRingtoneState(3L, "original", 7, "family"), states[2])
    }
}
