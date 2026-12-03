package com.skyplus.billdesk.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.skyplus.billdesk.data.db.dao.AuditDao
import com.skyplus.billdesk.data.db.dao.BillDao
import com.skyplus.billdesk.data.db.dao.InventoryDao
import com.skyplus.billdesk.data.db.dao.MenuDao
import com.skyplus.billdesk.data.db.dao.OrderDao
import com.skyplus.billdesk.data.db.dao.SettingsDao
import com.skyplus.billdesk.data.db.dao.UserDao
import com.skyplus.billdesk.data.db.entity.AuditLogEntity
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import com.skyplus.billdesk.data.db.entity.InventoryItemEntity
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.data.db.entity.OrderEntity
import com.skyplus.billdesk.data.db.entity.OrderItemEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import com.skyplus.billdesk.data.db.entity.SettingEntity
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
  ],
  version = AppDatabase.SCHEMA_VERSION,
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

  companion object {
    const val SCHEMA_VERSION = 1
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
        .build()
    }

    /** In-memory database for tests. Unencrypted on purpose: SQLCipher needs native libraries. */
    fun inMemory(context: Context): AppDatabase =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
  }
}
