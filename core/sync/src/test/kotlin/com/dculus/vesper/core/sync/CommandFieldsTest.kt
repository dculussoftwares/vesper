package com.dculus.vesper.core.sync

import com.google.firebase.Timestamp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommandFieldsTest {
    @Test
    fun aCommandExpiresThirtyDaysAfterItWasSent() {
        val now = Date(1_700_000_000_000)
        val fields = commandFields(RemoteCommand.LockAll, now)
        val expiresAt = fields["expiresAt"] as Timestamp
        assertEquals(now.time + TimeUnit.DAYS.toMillis(30), expiresAt.toDate().time)
    }

    @Test
    fun theWireFormatKeepsTheFieldsTheRulesRequire() {
        val fields = commandFields(RemoteCommand.LockAll, Date())
        assertEquals(setOf("type", "payload", "createdAt", "status", "expiresAt"), fields.keys)
        assertEquals("LOCK_ALL", fields["type"])
        assertEquals("pending", fields["status"])
        assertTrue(fields["payload"] is Map<*, *>)
    }
}
