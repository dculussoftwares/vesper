package com.dculus.vesper.feature.insights

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** The weekly notification's settings. Off until the person turns it on. */
internal interface WeeklySummaryStore {
    val enabled: Flow<Boolean>

    suspend fun setEnabled(enabled: Boolean)

    /** The day the last summary was posted, so a week is never announced twice. */
    suspend fun lastPosted(): LocalDate?

    suspend fun setLastPosted(date: LocalDate)
}

private val Context.weeklySummaryDataStore: DataStore<Preferences> by preferencesDataStore(name = "weekly_summary")

internal class DataStoreWeeklySummaryStore(
    private val store: DataStore<Preferences>,
) : WeeklySummaryStore {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.weeklySummaryDataStore)

    override val enabled: Flow<Boolean> = store.data.map { it[ENABLED] ?: false }.distinctUntilChanged()

    override suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    override suspend fun lastPosted(): LocalDate? = store.data.first()[LAST_POSTED]?.let(LocalDate::ofEpochDay)

    override suspend fun setLastPosted(date: LocalDate) {
        store.edit { it[LAST_POSTED] = date.toEpochDay() }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val LAST_POSTED = longPreferencesKey("lastPostedDay")
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class WeeklySummaryModule {
    @Binds
    @Singleton
    abstract fun store(impl: DataStoreWeeklySummaryStore): WeeklySummaryStore

    @Binds
    abstract fun scheduler(impl: WorkWeeklySummaryScheduler): WeeklySummaryScheduler

    @Binds
    abstract fun notifier(impl: AndroidWeeklySummaryNotifier): WeeklySummaryNotifier
}
