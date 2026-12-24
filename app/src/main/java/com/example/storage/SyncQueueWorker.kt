package com.example.storage

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.CoreDbApplication
import java.util.concurrent.TimeUnit

/**
 * Worker resiliente para vaciar cola_sync vía MQTT TLS QoS 1 con backoff exponencial.
 */
class SyncQueueWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as CoreDbApplication
        val settings = app.container.preferences.current()
        val res = app.container.pahoClient.flushQueue(port = settings.brokerPort, forceAllPending = false)
        return if (res.retriedCount > 0 && res.ackedCount == 0) Result.retry() else Result.success()
    }

    companion object {
        private const val WORK_NAME = "coredb_sync_queue_flush"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncQueueWorker>()
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
