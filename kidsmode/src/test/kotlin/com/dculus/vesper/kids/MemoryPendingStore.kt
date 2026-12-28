@file:Suppress("MatchingDeclarationName")

package com.dculus.vesper.kids

import com.dculus.vesper.core.sync.DeviceAuth
import com.dculus.vesper.core.sync.LinkHandshakeRepository
import com.dculus.vesper.kids.monitoring.MonitoringControl
import com.dculus.vesper.kids.monitoring.ParentLinkStore
import com.dculus.vesper.kids.monitoring.PendingLink
import com.dculus.vesper.kids.monitoring.PendingLinkStore
import com.dculus.vesper.kids.monitoring.SavedLinkSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal class MemoryPendingStore(
    override var token: String? = null,
    override var session: SavedLinkSession? = null,
) : PendingLinkStore

private object SignedInAuth : DeviceAuth {
    override val uid: Flow<String?> = flowOf("anon-uid")

    override suspend fun ensureSignedIn(): String? = "anon-uid"
}

internal fun pendingLink(
    handshake: LinkHandshakeRepository,
    links: ParentLinkStore,
    pending: PendingLinkStore = MemoryPendingStore(),
    control: MonitoringControl =
        object : MonitoringControl {
            override fun sync() = Unit
        },
    auth: DeviceAuth = SignedInAuth,
) = PendingLink(pending, handshake, links, control, auth)
