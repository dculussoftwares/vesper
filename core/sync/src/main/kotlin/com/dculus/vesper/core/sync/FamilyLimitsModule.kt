package com.dculus.vesper.core.sync

import com.google.firebase.firestore.FirebaseFirestore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Daily limit and bedtime of child phones; none without Firebase. */
@Module
@InstallIn(SingletonComponent::class)
internal object FamilyLimitsModule {
    @Provides
    @Singleton
    fun familyLimits(availability: FirebaseAvailability): FamilyLimitsRepository =
        if (availability.isConfigured) {
            FirebaseFamilyLimitsRepository(FirebaseFirestore.getInstance())
        } else {
            NoFamilyLimitsRepository
        }
}
