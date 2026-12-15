package com.dculus.vesper.kids

import com.dculus.vesper.core.model.AppSettings
import com.dculus.vesper.core.navigation.KidsHome
import com.dculus.vesper.core.navigation.KidsLink
import com.dculus.vesper.core.navigation.KidsPermissions
import com.dculus.vesper.core.sync.ApproveOutcome
import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.FakeLinkHandshakeRepository
import com.dculus.vesper.core.sync.LinkFailure
import com.dculus.vesper.core.testing.FakeSettingsRepository
import com.dculus.vesper.kids.monitoring.ParentLinkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class KidsStartViewModelTest {
    private class FakeDeviceAuth(
        existing: String? = null,
    ) : DeviceAuth {
        private val state = MutableStateFlow(existing)
        var signIns = 0
        override val uid: Flow<String?> = state

        override suspend fun ensureSignedIn(): String? {
            state.value?.let { return it }
            signIns++
            state.value = "anon-uid"
            return state.value
        }
    }

    private class MemoryLinkStore(
        override var parentName: String? = null,
    ) : ParentLinkStore {
        override var parentUid: String? = null
        override var deviceId: String? = null
    }

    private val handshake = FakeLinkHandshakeRepository()
    private val pending = MemoryPendingStore()

    private fun startViewModel(
        settings: FakeSettingsRepository,
        auth: DeviceAuth,
        links: ParentLinkStore,
    ) = KidsStartViewModel(settings, auth, links, pendingLink(handshake, links, pending, auth = auth))

    @Test
    fun aLinkTheServerMadeButThePhoneNeverSavedIsFinishedAtLaunch() {
        val links = MemoryLinkStore()
        pending.token = "tok"
        handshake.answerResult = ApproveOutcome.Linked("parent-1", "device-9", "Asha")
        assertEquals(KidsHome, startViewModel(settings(true), FakeDeviceAuth(), links).startRoute.value)
        assertEquals("device-9", links.deviceId)
        assertEquals("Asha", links.parentName)
        assertEquals(null, pending.token)
    }

    @Test
    fun anOfflineLaunchKeepsTheUnfinishedLinkForNextTime() {
        pending.token = "tok"
        handshake.answerResult = ApproveOutcome.Failed(LinkFailure.Network)
        assertEquals(KidsLink, startViewModel(settings(true), FakeDeviceAuth(), MemoryLinkStore()).startRoute.value)
        assertEquals("tok", pending.token)
    }

    @Test
    fun aDeadTokenIsForgotten() {
        pending.token = "tok"
        handshake.answerResult = ApproveOutcome.Failed(LinkFailure.Used)
        assertEquals(KidsLink, startViewModel(settings(true), FakeDeviceAuth(), MemoryLinkStore()).startRoute.value)
        assertEquals(null, pending.token)
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun settings(complete: Boolean) = FakeSettingsRepository(AppSettings(onboardingComplete = complete))

    @Test
    fun freshInstallStartsOnPermissions() {
        assertEquals(
            KidsPermissions,
            startViewModel(settings(false), FakeDeviceAuth(), MemoryLinkStore()).startRoute.value,
        )
    }

    @Test
    fun afterSetupTheAppOpensOnLink() {
        assertEquals(KidsLink, startViewModel(settings(true), FakeDeviceAuth(), MemoryLinkStore()).startRoute.value)
    }

    @Test
    fun aLinkedPhoneOpensOnHome() {
        val linked = MemoryLinkStore(parentName = "Asha")
        assertEquals(KidsHome, startViewModel(settings(true), FakeDeviceAuth(), linked).startRoute.value)
    }

    @Test
    fun aLinkedPhoneNeverGoesBackToPermissionsOrTheQr() {
        val linked = MemoryLinkStore(parentName = "Asha")
        assertEquals(KidsHome, startViewModel(settings(false), FakeDeviceAuth(), linked).startRoute.value)
    }

    @Test
    fun completingSetupSavesTheFlagButKeepsTheStartRoute() {
        val repository = settings(false)
        val viewModel = startViewModel(repository, FakeDeviceAuth(), MemoryLinkStore())
        runBlocking { viewModel.completeSetup() }
        assertEquals(true, runBlocking { repository.settings.first().onboardingComplete })
        assertEquals(KidsPermissions, viewModel.startRoute.value)
    }

    @Test
    fun firstLaunchSignsInAnonymously() {
        val auth = FakeDeviceAuth()
        startViewModel(settings(false), auth, MemoryLinkStore())
        assertEquals(1, auth.signIns)
        assertEquals("anon-uid", runBlocking { auth.uid.first() })
    }

    @Test
    fun laterLaunchesReuseTheExistingIdentity() {
        val auth = FakeDeviceAuth(existing = "anon-uid")
        startViewModel(settings(true), auth, MemoryLinkStore())
        assertEquals(0, auth.signIns)
    }
}
