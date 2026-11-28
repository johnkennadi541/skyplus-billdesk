package com.skyplus.billdesk.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.DeviceSequenceEntity
import com.skyplus.billdesk.data.local.entity.EventLogEntity
import com.skyplus.billdesk.data.local.entity.KitchenStationEntity
import com.skyplus.billdesk.data.local.entity.KotTicketEntity
import com.skyplus.billdesk.data.local.entity.KotTicketLineEntity
import com.skyplus.billdesk.data.local.entity.MenuCategoryEntity
import com.skyplus.billdesk.data.local.entity.MenuItemEntity
import com.skyplus.billdesk.data.local.entity.MenuItemTranslationEntity
import com.skyplus.billdesk.data.local.entity.OrderLineEntity
import com.skyplus.billdesk.data.local.entity.RestaurantOrderEntity
import com.skyplus.billdesk.data.local.entity.TableLeaseEntity

@Database(
    entities = [
        KitchenStationEntity::class,
        MenuCategoryEntity::class,
        MenuItemEntity::class,
        MenuItemTranslationEntity::class,
        RestaurantOrderEntity::class,
        OrderLineEntity::class,
        KotTicketEntity::class,
        KotTicketLineEntity::class,
        EventLogEntity::class,
        DeviceSequenceEntity::class,
        TableLeaseEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class KitchenPosDatabase : RoomDatabase() {
    abstract fun dao(): KitchenPosDao

    companion object {
        @Volatile
        private var INSTANCE: KitchenPosDatabase? = null

        fun getInstance(context: Context): KitchenPosDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                KitchenPosDatabase::class.java,
                "kitchen_pos.db"
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        // Guard the authoritative log against accidental mutation/deletion.
                        db.execSQL("CREATE TRIGGER IF NOT EXISTS event_log_no_update BEFORE UPDATE ON event_log BEGIN SELECT RAISE(ABORT, 'event_log is append-only'); END")
                        db.execSQL("CREATE TRIGGER IF NOT EXISTS event_log_no_delete BEFORE DELETE ON event_log BEGIN SELECT RAISE(ABORT, 'event_log is append-only'); END")
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys = ON")
                    }
                })
                .build()
                .also { INSTANCE = it }
        }
    }
}
