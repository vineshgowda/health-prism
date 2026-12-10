package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.SourceBucket
import java.util.Locale

object SourceClassifier {
    val DEFAULT_SAMSUNG_PACKAGES = setOf(
        "com.sec.android.app.shealth"
    )

    val DEFAULT_GOOGLE_PACKAGES = setOf(
        "com.fitbit.fitbitmobile",
        "com.google.android.apps.fitness",
        "com.google.android.apps.healthdata"
    )

    fun classify(
        packageName: String,
        customOverrides: Map<String, SourceBucket> = emptyMap()
    ): SourceBucket {
        val normalized = packageName.trim().lowercase(Locale.US)
        if (normalized.isEmpty()) return SourceBucket.OTHER

        customOverrides.entries.firstOrNull {
            it.key.trim().lowercase(Locale.US) == normalized
        }?.let { return it.value }

        return when (normalized) {
            in DEFAULT_SAMSUNG_PACKAGES -> SourceBucket.SAMSUNG
            in DEFAULT_GOOGLE_PACKAGES -> SourceBucket.GOOGLE
            else -> SourceBucket.OTHER
        }
    }
}
