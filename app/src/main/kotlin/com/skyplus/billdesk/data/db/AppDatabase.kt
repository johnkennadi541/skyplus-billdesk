package com.skyplus.billdesk.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.skyplus.billdesk.data.db.dao.AuditDao
import com.skyplus.billdesk.data.db.dao.BillDao
import com.skyplus.billdesk.data.db.dao.InventoryDao
import com.skyplus.billdesk.data.db.dao.KhataDao
import com.skyplus.billdesk.data.db.dao.SyncOutboxDao
import com.skyplus.billdesk.data.db.dao.MenuDao
import com.skyplus.billdesk.data.db.dao.OrderDao
import com.skyplus.billdesk.data.db.dao.SettingsDao
import com.skyplus.billdesk.data.db.dao.UserDao
import com.skyplus.billdesk.data.db.entity.AuditLogEntity
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import com.skyplus.billdesk.data.db.entity.CreditEntryEntity
import com.skyplus.billdesk.data.db.entity.CustomerEntity
import com.skyplus.billdesk.data.db.entity.InventoryItemEntity
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.data.db.entity.OrderEntity
import com.skyplus.billdesk.data.db.entity.OrderItemEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import com.skyplus.billdesk.data.db.entity.SettingEntity
import com.skyplus.billdesk.data.db.entity.SyncOutboxEntity
import com.skyplus.billdesk.data.db.entity.StockMovementEntity
import com.skyplus.billdesk.data.db.entity.UserEntity
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory

/**
 * The device database: Room over an SQLCipher-encrypted file.
 *
 * Version starts at 1, as docs/database-schema.md requires. Every later change
 * ships a written migration and a test that opens an old database and upgrades
 * it — `fallbackToDestructiveMigration` is not acceptable once real bills exist,
 * so it is deliberately absent.
 *
 * The passphrase comes from [DatabasePassphraseProvider], which keeps it wrapped
 * by an Android Keystore key that never leaves the device. A database file copied
 * off the phone is therefore unreadable.
 */
@Database(
  entities = [
    UserEntity::class,
    CategoryEntity::class,
    MenuItemEntity::class,
    OrderEntity::class,
    OrderItemEntity::class,
    BillEntity::class,
    BillItemEntity::class,
    PaymentEntity::class,
    InventoryItemEntity::class,
    StockMovementEntity::class,
    SettingEntity::class,
    AuditLogEntity::class,
    CustomerEntity::class,
    CreditEntryEntity::class,
    SyncOutboxEntity::class,
  ],
  version = AppDatabase.SCHEMA_VERSION,
  // Kept off: with it on, the debug and release KSP tasks both read and write the
  // same schema file and the build fails intermittently with "Empty schema file".
  // The version-1 JSON this project needs is committed under app/schemas, which is
  // what MigrationTest builds its old database from. To capture a future version,
  // flip this to true for one CI run and download the room-schemas artifact.
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun userDao(): UserDao
  abstract fun menuDao(): MenuDao
  abstract fun orderDao(): OrderDao
  abstract fun billDao(): BillDao
  abstract fun inventoryDao(): InventoryDao
  abstract fun settingsDao(): SettingsDao
  abstract fun auditDao(): AuditDao
  abstract fun khataDao(): KhataDao
  abstract fun syncOutboxDao(): SyncOutboxDao

  companion object {
    const val SCHEMA_VERSION = 4
    const val DATABASE_NAME = "skyplus_billdesk.db"

    /**
     * Opens the encrypted database. [passphrase] is the raw bytes of the
     * passphrase from [DatabasePassphraseProvider] — never a string literal, and
     * never logged.
     */
    fun build(context: Context, passphrase: ByteArray): AppDatabase {
      SQLiteDatabase.loadLibs(context)
      return Room
        .databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
        .openHelperFactory(SupportFactory(passphrase))
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
        .build()
    }

    /**
     * Version 1 to 2: the khata tables.
     *
     * Two new tables and nothing else, so no existing row is touched. It is written
     * out rather than left to a destructive fallback because a shop's saved bills
     * must survive an app update.
     */
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS `customers` (" +
              "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
              "`name` TEXT NOT NULL, `phone` TEXT NOT NULL, " +
              "`createdAtEpochMillis` INTEGER NOT NULL, `isActive` INTEGER NOT NULL)",
          )
          db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_customers_phone` ON `customers` (`phone`)")
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS `credit_entries` (" +
              "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
              "`customerId` INTEGER NOT NULL, `billId` INTEGER, " +
              "`type` TEXT NOT NULL, `amountPaise` INTEGER NOT NULL, " +
              "`atEpochMillis` INTEGER NOT NULL, `byRole` TEXT NOT NULL, `note` TEXT NOT NULL)",
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_credit_entries_customerId_atEpochMillis` " +
              "ON `credit_entries` (`customerId`, `atEpochMillis`)",
          )
        }
      }

    /**
     * Version 2 to 3: split bills.
     *
     * One column, defaulted, so every existing bill line keeps payer 0 and no row is
     * rewritten. ALTER TABLE ADD COLUMN with a default is safe on SQLite and does not
     * need a table copy.
     */
    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE `bill_items` ADD COLUMN `payerIndex` INTEGER NOT NULL DEFAULT 0")
        }
      }

    /** Version 3 to 4: the sync outbox. One new table, nothing touched. */
    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sync_outbox` (" +
              "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
              "`entityType` TEXT NOT NULL, `entityId` INTEGER NOT NULL, `operation` TEXT NOT NULL, " +
              "`enqueuedAtEpochMillis` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, " +
              "`lastError` TEXT, `syncedAtEpochMillis` INTEGER)",
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sync_outbox_syncedAtEpochMillis_enqueuedAtEpochMillis` " +
              "ON `sync_outbox` (`syncedAtEpochMillis`, `enqueuedAtEpochMillis`)",
          )
        }
      }

    /** In-memory database for tests. Unencrypted on purpose: SQLCipher needs native libraries. */
    fun inMemory(context: Context): AppDatabase =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
  }
}
