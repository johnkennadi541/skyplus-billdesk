package com.skyplus.billdesk.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The upgrade from version 1 to version 2, against a real version-1 database.
 *
 * A shop that updates the app must not lose a single saved bill, so this builds a
 * version-1 database from the exported schema — the same CREATE statements and the
 * same identity hash Room itself wrote — puts a row in it, then opens it with the
 * version-2 code and checks two things: the old row is still there, and the new
 * khata tables answer queries.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

  private lateinit var context: Context
  private lateinit var databaseFile: File

  private val databaseName = "migration-test.db"

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    context.deleteDatabase(databaseName)
    databaseFile = context.getDatabasePath(databaseName)
    databaseFile.parentFile?.mkdirs()
  }

  @After
  fun tearDown() {
    context.deleteDatabase(databaseName)
  }

  private fun schemaJson(): JSONObject {
    val candidates =
      listOf(File("schemas/$DATABASE_CLASS/1.json"), File("app/schemas/$DATABASE_CLASS/1.json"))
    val file = candidates.firstOrNull { it.exists() }
      ?: error("The exported version-1 schema was not found next to the module")
    return JSONObject(file.readText())
  }

  private fun buildVersionOneDatabase() {
    val json = schemaJson().getJSONObject("database")
    val db = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
    db.version = 1

    json.getJSONArray("entities").let { entities ->
      for (index in 0 until entities.length()) {
        val entity = entities.getJSONObject(index)
        val tableName = entity.getString("tableName")
        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
        val indices = entity.optJSONArray("indices")
        if (indices != null) {
          for (i in 0 until indices.length()) {
            // Room writes the index statements with the same placeholder.
            db.execSQL(
              indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", tableName),
            )
          }
        }
      }
    }

    db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
    db.execSQL(
      "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '${json.getString("identityHash")}')",
    )

    // A row that must survive the upgrade.
    db.execSQL("INSERT INTO settings (key, value) VALUES ('restaurant_name', 'Anandha Bhavan')")
    db.close()
  }

  private fun openLatest(): AppDatabase =
    Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
      .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
      .allowMainThreadQueries()
      .build()

  @Test
  fun `a version one database upgrades without losing its data`() = runTest {
    buildVersionOneDatabase()

    val database = openLatest()
    try {
      assertEquals(
        "the settings row from version 1 must survive",
        "Anandha Bhavan",
        database.settingsDao().get("restaurant_name"),
      )
      assertEquals("the database is now at version 4", 4, database.openHelper.readableDatabase.version)
    } finally {
      database.close()
    }
  }

  @Test
  fun `a bill line from before the split still reads as payer zero`() = runTest {
    buildVersionOneDatabase()

    val database = openLatest()
    try {
      val billId =
        database.billDao().insertBill(
          com.skyplus.billdesk.data.db.entity.BillEntity(
            billNumber = "B-000900",
            createdAtEpochMillis = 5L,
            orderType = "DINE_IN",
            subtotalPaise = 1_000L,
            taxPaise = 0L,
            serviceChargePaise = 0L,
            discountPaise = 0L,
            grandTotalPaise = 1_000L,
            createdByRole = "CASHIER",
          ),
        )
      database.billDao().insertLines(
        listOf(
          com.skyplus.billdesk.data.db.entity.BillItemEntity(
            billId = billId,
            menuItemId = 1,
            nameSnapshot = "Veg Meals",
            unitPricePaise = 1_000L,
            quantity = 1,
          ),
        ),
      )
      assertEquals(0, database.billDao().linesFor(billId).single().payerIndex)
    } finally {
      database.close()
    }
  }

  @Test
  fun `the sync outbox exists after the upgrade`() = runTest {
    buildVersionOneDatabase()

    val database = openLatest()
    try {
      assertEquals(0, database.syncOutboxDao().pendingCount())
    } finally {
      database.close()
    }
  }

  @Test
  fun `the khata tables exist after the upgrade`() = runTest {
    buildVersionOneDatabase()

    val database = openLatest()
    try {
      // Both would throw if the migration had not created them.
      assertTrue(database.khataDao().customersWithBalance().isEmpty())
      val id =
        database
          .khataDao()
          .insertCustomer(
            com.skyplus.billdesk.data.db.entity.CustomerEntity(
              name = "Murugan",
              phone = "9876543210",
              createdAtEpochMillis = 1L,
            ),
          )
      assertEquals(1, database.khataDao().customersWithBalance().size)
      assertEquals(1L, id)
    } finally {
      database.close()
    }
  }

  private companion object {
    const val DATABASE_CLASS = "com.skyplus.billdesk.data.db.AppDatabase"
  }
}
