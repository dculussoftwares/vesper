package com.dculus.vesper.core.sync

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/** Declares the set of command handlers, which may be empty; the Kids app contributes its own with `@IntoSet`. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class CommandModule {
    @Multibinds
    abstract fun handlers(): Set<@JvmSuppressWildcards CommandHandler>
}
