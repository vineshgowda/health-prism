package com.vinesh.healthprism.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.vinesh.healthprism.HealthPrismApp

class HistoryBackfillWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? HealthPrismApp ?: return Result.failure()
        val res = app.syncCoordinator.backfillHistory()
        return if (res.success) Result.success() else Result.retry()
    }
}
