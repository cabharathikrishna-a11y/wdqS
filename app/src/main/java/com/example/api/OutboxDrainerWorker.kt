package com.example.api

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.AppDatabase

class OutboxDrainerWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.d("OutboxDrainerWorker", "Starting WorkManager-backed outbox drain...")
        return try {
            val db = AppDatabase.getInstance(appContext)
            val items = db.outboxQueueDao().getPendingQueueDirect()
            if (items.isNotEmpty()) {
                Log.d("OutboxDrainerWorker", "Found ${items.size} pending items to drain via WorkManager.")
                OutboxDrainer.processQueue(appContext, items)
            }
            Result.success()
        } catch (e: Exception) {
            Log.e("OutboxDrainerWorker", "Failed to drain outbox via WorkManager: ${e.message}", e)
            Result.retry()
        }
    }
}
