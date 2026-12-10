package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.SourceBucket
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceClassifierTest {

    @Test
    fun classifiesSamsungHealthPackage() {
        assertEquals(SourceBucket.SAMSUNG, SourceClassifier.classify("com.sec.android.app.shealth"))
        assertEquals(SourceBucket.SAMSUNG, SourceClassifier.classify("COM.SEC.ANDROID.APP.SHEALTH"))
    }

    @Test
    fun classifiesGoogleHealthAndFitbitPackages() {
        assertEquals(SourceBucket.GOOGLE, SourceClassifier.classify("com.fitbit.FitbitMobile"))
        assertEquals(SourceBucket.GOOGLE, SourceClassifier.classify("com.google.android.apps.fitness"))
        assertEquals(SourceBucket.GOOGLE, SourceClassifier.classify("com.google.android.apps.healthdata"))
    }

    @Test
    fun classifiesUnknownAndBlankPackagesAsOther() {
        assertEquals(SourceBucket.OTHER, SourceClassifier.classify("com.withings.wiscale2"))
        assertEquals(SourceBucket.OTHER, SourceClassifier.classify(""))
        assertEquals(SourceBucket.OTHER, SourceClassifier.classify("   "))
    }

    @Test
    fun customOverridesTakePrecedenceOverDefaults() {
        val overrides = mapOf(
            "com.withings.wiscale2" to SourceBucket.GOOGLE,
            "com.sec.android.app.shealth" to SourceBucket.OTHER
        )
        assertEquals(SourceBucket.GOOGLE, SourceClassifier.classify("com.withings.wiscale2", overrides))
        assertEquals(SourceBucket.OTHER, SourceClassifier.classify("com.sec.android.app.shealth", overrides))
    }
}
