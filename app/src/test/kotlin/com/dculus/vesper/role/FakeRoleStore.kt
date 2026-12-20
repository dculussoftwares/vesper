package com.dculus.vesper.role

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeRoleStore(
    initial: AppRole? = null,
) : RoleStore {
    private val state = MutableStateFlow(initial)
    override val role: StateFlow<AppRole?> = state

    override fun set(role: AppRole) {
        state.value = role
    }
}
