package com.skyplus.billdesk

import android.app.Application
import com.skyplus.billdesk.data.backup.DailyBackupScheduler

class BillDeskApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DailyBackupScheduler.schedule(this)
    }
}
