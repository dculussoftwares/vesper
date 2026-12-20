package com.dculus.vesper.role

import android.content.Context
import android.content.SharedPreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What this phone is for: a parent's own phone (self-blocking and linked children), or a child's phone. */
enum class AppRole { PARENT, CHILD }

/**
 * Which [AppRole] this install plays. `null` until chosen: a fresh install asks first, and an install from before
 * the choice existed was always a parent's, so it is stored as [AppRole.PARENT] on its first start.
 *
 * Plain preferences, not DataStore: the boot receiver and the engine hosts need a synchronous read.
 */
interface RoleStore {
    val role: StateFlow<AppRole?>

    fun set(role: AppRole)
}

val RoleStore.current: AppRole? get() = role.value

/** True while this phone is a child's: nothing of the parent side (account, push, stats) may run then. */
val RoleStore.isChild: Boolean get() = current == AppRole.CHILD

@Singleton
internal class SharedPreferencesRoleStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : RoleStore {
        private val prefs: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        private val state = MutableStateFlow(prefs.getString(KEY_ROLE, null)?.let(::parse))

        override val role: StateFlow<AppRole?> = state.asStateFlow()

        override fun set(role: AppRole) {
            // commit(): the engine hosts and the boot receiver read it straight away, possibly from another process
            // start.
            prefs.edit().putString(KEY_ROLE, role.name).commit()
            state.value = role
        }

        private fun parse(value: String): AppRole? = AppRole.entries.firstOrNull { it.name == value }

        private companion object {
            const val FILE = "vesper_role"
            const val KEY_ROLE = "role"
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal abstract class RoleModule {
    @Binds
    abstract fun store(impl: SharedPreferencesRoleStore): RoleStore
}
