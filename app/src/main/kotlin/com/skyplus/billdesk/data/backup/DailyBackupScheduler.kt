package com.skyplus.billdesk.data.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object DailyBackupScheduler {
    private const val UNIQUE_WORK_NAME = "skyplus-daily-local-backup"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<DailyLocalBackupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.NONE)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
        )
    }
}
