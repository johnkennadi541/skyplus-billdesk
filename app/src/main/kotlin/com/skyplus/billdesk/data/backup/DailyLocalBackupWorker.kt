package com.skyplus.billdesk.data.backup

import android.content.Context
import androidx.room.RoomDatabase
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.skyplus.billdesk.data.local.KitchenPosDatabase

class DailyLocalBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        val backup = LocalBackupManager(applicationContext).createBackup()
        Result.success(androidx.work.workDataOf("path" to backup.file.name, "createdAt" to backup.createdAtMillis))
    } catch (failure: Exception) {
        Result.retry()
    }
}
