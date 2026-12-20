package com.dculus.vesper.role

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The screens' handle on [RoleStore] and [RoleSwitcher]. */
@HiltViewModel
class RoleViewModel
    @Inject
    constructor(
        private val store: RoleStore,
        private val switcher: RoleSwitcher,
    ) : ViewModel() {
        val role: StateFlow<AppRole?> = store.role

        fun confirmParent() = switcher.confirmParent()

        fun useAsChildPhone() {
            viewModelScope.launch { switcher.useAsChildPhone() }
        }

        fun useAsParentPhone() {
            viewModelScope.launch { switcher.useAsParentPhone() }
        }
    }
