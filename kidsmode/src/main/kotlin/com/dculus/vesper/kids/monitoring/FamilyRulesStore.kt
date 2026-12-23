package com.dculus.vesper.kids.monitoring

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dculus.vesper.core.blocking.engine.FamilyRulesSource
import com.dculus.vesper.core.model.AppBonus
import com.dculus.vesper.core.model.Bedtime
import com.dculus.vesper.core.model.DayBonus
import com.dculus.vesper.core.model.DaysOfWeek
import com.dculus.vesper.core.model.FamilyLimits
import com.dculus.vesper.core.model.FamilyRules
import com.dculus.vesper.core.model.TimeRange
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import timber.log.Timber
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class FamilyRulesData

private val DAILY = intPreferencesKey("daily_mins")
private val BED_START = intPreferencesKey("bedtime_start_minute")
private val BED_END = intPreferencesKey("bedtime_end_minute")
private val BED_DAYS = intPreferencesKey("bedtime_days")
private val DAY_BONUSES = stringPreferencesKey("day_bonuses")
private val APP_BONUSES = stringPreferencesKey("app_bonuses")

private const val MINS_PER_HOUR = 60

/** An app grant is stored as [id, package, minutes, end]. */
private const val APP_UNTIL = 3

/** Bonus entries older than this are dropped: no command older than a day is ever run again. */
private const val KEEP_DAYS = 3L

/**
 * This phone's copy of the parent's daily limit and bedtime, plus the bonus time received. The blocking engine reads
 * it, so the limits hold offline and after a restart. Each bonus is stored with its command id, in the same write
 * that applies it, so a redelivered command never counts twice.
 */
@Singleton
class FamilyRulesStore
    @Inject
    internal constructor(
        @FamilyRulesData private val data: DataStore<Preferences>,
        private val clock: Clock,
    ) : FamilyRulesSource {
        private class Grant(
            val id: String,
            val date: LocalDate,
            val mins: Int,
        )

        private class AppGrant(
            val id: String,
            val bonus: AppBonus,
        )

        override fun observe(): Flow<FamilyRules> =
            data.data
                .catch {
                    if (it !is IOException) throw it
                    Timber.w(it, "Family rules unreadable")
                    emit(emptyPreferences())
                }.map { prefs ->
                    FamilyRules(
                        limits = FamilyLimits(prefs[DAILY], bedtimeOf(prefs)),
                        bonuses = dayGrants(prefs).map { DayBonus(it.date, it.mins) },
                        appBonuses = appGrants(prefs).map { it.bonus },
                    )
                }.distinctUntilChanged()

        suspend fun setLimits(limits: FamilyLimits) {
            data.edit { prefs ->
                val daily = limits.dailyMins
                if (daily == null) prefs.remove(DAILY) else prefs[DAILY] = daily
                val bedtime = limits.bedtime
                if (bedtime == null) {
                    prefs.remove(BED_START)
                    prefs.remove(BED_END)
                    prefs.remove(BED_DAYS)
                } else {
                    prefs[BED_START] = bedtime.range.start.minuteOfDay()
                    prefs[BED_END] = bedtime.range.end.minuteOfDay()
                    prefs[BED_DAYS] = bedtime.days.mask
                }
            }
        }

        /** [mins] more on [date]'s daily limit, once per [id]. Returns when it is on disk. */
        suspend fun addDayBonus(
            id: String,
            date: LocalDate,
            mins: Int,
        ) {
            data.edit { prefs ->
                val kept = dayGrants(prefs).filter { it.date >= today().minusDays(KEEP_DAYS) }
                if (kept.none { it.id == id }) {
                    prefs[DAY_BONUSES] =
                        JSONArray(
                            (kept + Grant(id, date, mins)).map {
                                JSONArray().put(it.id).put(it.date.toEpochDay()).put(it.mins)
                            },
                        ).toString()
                }
            }
        }

        /**
         * Records [mins] more on [pkg] from now, once per [id], and returns when it ends. A redelivery returns the
         * end recorded the first time, so the app is not opened for longer.
         */
        suspend fun appBonusUntil(
            id: String,
            pkg: String,
            mins: Int,
        ): Instant {
            var until = clock.instant().plus(Duration.ofMinutes(mins.toLong()))
            data.edit { prefs ->
                val oldest = clock.instant().minus(Duration.ofDays(KEEP_DAYS))
                val kept = appGrants(prefs).filter { it.bonus.until >= oldest }
                val known = kept.firstOrNull { it.id == id }
                if (known != null) {
                    until = known.bonus.until
                } else {
                    prefs[APP_BONUSES] =
                        JSONArray(
                            (kept + AppGrant(id, AppBonus(pkg, mins, until))).map {
                                JSONArray()
                                    .put(it.id)
                                    .put(it.bonus.pkg)
                                    .put(it.bonus.mins)
                                    .put(it.bonus.until.toEpochMilli())
                            },
                        ).toString()
                }
            }
            return until
        }

        /** The parent is gone: no limits, no bonus. */
        suspend fun clear() {
            data.edit { it.clear() }
        }

        private fun today(): LocalDate = clock.instant().atZone(clock.zone).toLocalDate()

        private fun bedtimeOf(prefs: Preferences): Bedtime? {
            val start = prefs[BED_START]
            val end = prefs[BED_END]
            val days = prefs[BED_DAYS]
            return if (start != null && end != null && days != null) {
                Bedtime(TimeRange(timeOf(start), timeOf(end)), DaysOfWeek(days))
            } else {
                null
            }
        }

        private fun dayGrants(prefs: Preferences): List<Grant> =
            rows(prefs[DAY_BONUSES]) { Grant(it.getString(0), LocalDate.ofEpochDay(it.getLong(1)), it.getInt(2)) }

        private fun appGrants(prefs: Preferences): List<AppGrant> =
            rows(prefs[APP_BONUSES]) {
                val until = Instant.ofEpochMilli(it.getLong(APP_UNTIL))
                AppGrant(it.getString(0), AppBonus(it.getString(1), it.getInt(2), until))
            }

        private fun <T> rows(
            json: String?,
            row: (JSONArray) -> T,
        ): List<T> =
            try {
                val array = JSONArray(json ?: "[]")
                List(array.length()) { row(array.getJSONArray(it)) }
            } catch (e: JSONException) {
                Timber.w(e, "Bonus time unreadable; starting over")
                emptyList()
            }
    }

private fun LocalTime.minuteOfDay(): Int = hour * MINS_PER_HOUR + minute

private fun timeOf(minuteOfDay: Int): LocalTime = LocalTime.of(minuteOfDay / MINS_PER_HOUR, minuteOfDay % MINS_PER_HOUR)

private val Context.familyRulesData: DataStore<Preferences> by preferencesDataStore(name = "kids_family_rules")

@Module
@InstallIn(SingletonComponent::class)
internal abstract class FamilyRulesModule {
    /** The blocking engine's family inputs exist only where this module does: the Kids app. */
    @Binds
    abstract fun source(impl: FamilyRulesStore): FamilyRulesSource

    companion object {
        @Provides
        @Singleton
        @FamilyRulesData
        fun data(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> = context.familyRulesData
    }
}
