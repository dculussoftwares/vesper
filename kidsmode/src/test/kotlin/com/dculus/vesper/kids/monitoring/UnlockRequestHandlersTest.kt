package com.dculus.vesper.kids.monitoring

import com.dculus.vesper.core.blocking.engine.TemporaryAllowances
import com.dculus.vesper.core.model.TemporaryAllowance
import com.dculus.vesper.core.sync.CommandExecutor
import com.dculus.vesper.core.sync.CommandStatus
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.FakeDeviceBlocksRepository
import com.dculus.vesper.core.sync.RemoteCommand
import com.dculus.vesper.core.testing.FakeBlockRepository
import com.dculus.vesper.core.testing.FakeLockedAppsRepository
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.core.testing.TestClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeAllowances : TemporaryAllowances {
    val state = MutableStateFlow<List<TemporaryAllowance>>(emptyList())

    override fun observe(): Flow<List<TemporaryAllowance>> = state

    override fun clear() {
        state.value = emptyList()
    }

    override fun grant(
        pkg: String,
        until: Instant,
    ) {
        state.value = state.value + TemporaryAllowance(pkg, until)
    }
}

class UnlockRequestHandlersTest {
    private val told = mutableListOf<String>()
    private val answers =
        object : AnswerNotifier {
            override fun approved(
                reqId: String,
                pkg: String,
                mins: Int,
            ) {
                told += "$reqId $pkg +$mins"
            }

            override fun denied(
                reqId: String,
                pkg: String,
            ) {
                told += "$reqId $pkg no"
            }
        }
    private val clock = TestClock()
    private val requests = FakePendingRequestStore()
    private val allowances = FakeAllowances()
    private val links =
        object : ParentLinkStore {
            override var parentName: String? = "Asha"
            override var parentUid: String? = "parent-1"
            override var deviceId: String? = "device-1"
        }
    private val signedIn =
        object : DeviceAuth {
            override val uid = flowOf<String?>("child")

            override suspend fun ensureSignedIn() = "child"
        }
    private val mirror =
        ParentRulesMirror(
            FakeDeviceBlocksRepository(),
            signedIn,
            FakeBlockRepository(),
            FakeLockedAppsRepository(),
            FakeSettingsRepository(),
            links,
        )
    private val executor =
        CommandExecutor(
            setOf(
                ApproveRequestHandler(requests, allowances, mirror, clock, answers),
                DenyRequestHandler(requests, mirror, answers),
            ),
        )

    @Test
    fun approvingOpensTheAppForTheApprovedMinutes() =
        runTest {
            requests.remember("r1", "com.instagram.android")
            val status = executor.execute(RemoteCommand.ApproveRequest("r1", 30))
            assertEquals(CommandStatus.DONE, status)
            assertEquals(
                listOf(TemporaryAllowance("com.instagram.android", clock.instant().plus(Duration.ofMinutes(30)))),
                allowances.state.value,
            )
            assertNull(requests.packageOf("r1"))
            assertEquals(1, told.size)
            assertTrue(told.single().contains("+"))
        }

    @Test
    fun anUnknownRequestFailsAndUnlocksNothing() =
        runTest {
            assertEquals(CommandStatus.FAILED, executor.execute(RemoteCommand.ApproveRequest("nope", 15)))
            assertEquals(emptyList(), allowances.state.value)
        }

    @Test
    fun denyingForgetsTheRequestAndUnlocksNothing() =
        runTest {
            requests.remember("r1", "com.instagram.android")
            assertEquals(CommandStatus.DONE, executor.execute(RemoteCommand.DenyRequest("r1")))
            assertNull(requests.packageOf("r1"))
            assertEquals(emptyList(), allowances.state.value)
            assertEquals(1, told.size)
            assertTrue(told.single().endsWith(" no"))
        }

    @Test
    fun anApprovalAfterTheUnlinkFails() =
        runTest {
            requests.remember("r1", "com.instagram.android")
            links.parentUid = null
            assertEquals(CommandStatus.FAILED, executor.execute(RemoteCommand.ApproveRequest("r1", 15)))
            assertEquals(emptyList(), allowances.state.value)
        }
}
