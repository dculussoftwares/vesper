package com.dculus.vesper.core.sync

import com.dculus.vesper.core.data.repository.AccountProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The profile of the signed-in parent account: the first word of its display name, null when there is none. */
internal class AuthAccountProfileRepository(
    private val auth: AuthRepository,
) : AccountProfileRepository {
    override fun observeFirstName(): Flow<String?> =
        auth.currentUser.map { firstNameOf(it?.displayName) }.distinctUntilChanged()
}

internal fun firstNameOf(displayName: String?): String? =
    displayName?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() }
