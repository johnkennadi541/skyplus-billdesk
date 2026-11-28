package com.skyplus.billdesk.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.BillEntity
import com.skyplus.billdesk.data.local.entity.BillItemEntity
import com.skyplus.billdesk.data.local.entity.BillPaymentEntity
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

@Database(entities = [KitchenStationEntity::class, MenuCategoryEntity::class, MenuItemEntity::class,
    MenuItemTranslationEntity::class, RestaurantOrderEntity::class, OrderLineEntity::class,
    KotTicketEntity::class, KotTicketLineEntity::class, EventLogEntity::class, DeviceSequenceEntity::class,
    TableLeaseEntity::class, BillEntity::class, BillItemEntity::class, BillPaymentEntity::class],
    version = 2, exportSchema = true)
abstract class KitchenPosDatabase : RoomDatabase() {
    abstract fun dao(): KitchenPosDao

    companion object {
        @Volatile private var INSTANCE: KitchenPosDatabase? = null
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS bills (id TEXT NOT NULL, orderId TEXT NOT NULL, billNumber TEXT NOT NULL, splitGroupId TEXT NOT NULL, splitIndex INTEGER NOT NULL, splitCount INTEGER NOT NULL, createdAtEpochMillis INTEGER NOT NULL, subtotalPaise INTEGER NOT NULL, taxPaise INTEGER NOT NULL, discountPaise INTEGER NOT NULL, grandTotalPaise INTEGER NOT NULL, paidPaise INTEGER NOT NULL, status TEXT NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bills_orderId ON bills(orderId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bills_createdAtEpochMillis ON bills(createdAtEpochMillis)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bills_splitGroupId ON bills(splitGroupId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS bill_items (id TEXT NOT NULL, billId TEXT NOT NULL, menuItemId TEXT NOT NULL, nameSnapshot TEXT NOT NULL, unitPricePaise INTEGER NOT NULL, quantity INTEGER NOT NULL, taxBasisPoints INTEGER NOT NULL, taxPaise INTEGER NOT NULL, lineTotalPaise INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(billId) REFERENCES bills(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bill_items_billId ON bill_items(billId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bill_items_menuItemId ON bill_items(menuItemId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS bill_payments (id TEXT NOT NULL, billId TEXT NOT NULL, mode TEXT NOT NULL, amountPaise INTEGER NOT NULL, paidAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(billId) REFERENCES bills(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bill_payments_billId ON bill_payments(billId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bill_payments_paidAtEpochMillis ON bill_payments(paidAtEpochMillis)")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS event_log_no_update BEFORE UPDATE ON event_log BEGIN SELECT RAISE(ABORT, 'event_log is append-only'); END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS event_log_no_delete BEFORE DELETE ON event_log BEGIN SELECT RAISE(ABORT, 'event_log is append-only'); END")
            }
        }

        fun getInstance(context: Context): KitchenPosDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, KitchenPosDatabase::class.java, "kitchen_pos.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        createEventLogGuards(db)
                    }
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys = ON")
                        createEventLogGuards(db)
                    }
                })
                .build().also { INSTANCE = it }
        }

        private fun createEventLogGuards(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TRIGGER IF NOT EXISTS event_log_no_update BEFORE UPDATE ON event_log BEGIN SELECT RAISE(ABORT, 'event_log is append-only'); END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS event_log_no_delete BEFORE DELETE ON event_log BEGIN SELECT RAISE(ABORT, 'event_log is append-only'); END")
        }
    }
}
