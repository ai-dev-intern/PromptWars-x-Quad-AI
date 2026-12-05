package com.safelayer.database

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.safelayer.SafeLayerApp

class RetentionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val dao = (applicationContext as SafeLayerApp).database.safety()
        val now = System.currentTimeMillis()
        dao.expire(now - EVIDENCE_TTL)
        dao.expireFlags(now)
        return Result.success()
    }
}
