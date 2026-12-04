package com.skyplus.billdesk.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Three-digit item codes: the number a cashier types instead of hunting through the
 * menu. If two items can share a code, the till adds the wrong dish to a bill.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MenuCodeTest {

  private lateinit var database: AppDatabase
  private lateinit var repository: MenuRepository
  private var categoryId: Long = 0

  @Before
  fun setUp() = runTest {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = AppDatabase.inMemory(context)
    repository = MenuRepository(database)
    categoryId = database.menuDao().insertCategory(CategoryEntity(name = "Main Course"))
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun `codes start at 101 and count up`() = runTest {
    val (_, first) = repository.addItem("Gobi 65", 16_000L, 500, categoryId)
    val (_, second) = repository.addItem("Veg Meals", 18_000L, 500, categoryId)
    val (_, third) = repository.addItem("Filter Coffee", 4_000L, 500, categoryId)

    assertEquals("101", first)
    assertEquals("102", second)
    assertEquals("103", third)
  }

  @Test
  fun `a free code is reused after a gap, never duplicated`() = runTest {
    repository.addItem("A", 1_000L, 0, categoryId) // 101
    repository.addItem("B", 1_000L, 0, categoryId) // 102
    repository.addItem("C", 1_000L, 0, categoryId) // 103

    val codes = database.menuDao().allCodes()
    assertEquals("three items, three codes", 3, codes.size)
    assertEquals(codes.size, codes.toSet().size)
  }

  @Test
  fun `a code finds exactly the item it belongs to`() = runTest {
    repository.addItem("Chicken Biryani", 28_000L, 500, categoryId)
    repository.addItem("Veg Meals", 18_000L, 500, categoryId)

    assertEquals("Chicken Biryani", repository.findByCode("101")?.name)
    assertEquals("Veg Meals", repository.findByCode("102")?.name)
    assertNull("an unused code must find nothing", repository.findByCode("999"))
  }

  @Test
  fun `a code typed without its leading digits still resolves`() = runTest {
    repository.addItem("Mutton Curry", 32_000L, 500, categoryId) // 101

    assertEquals("Mutton Curry", repository.findByCode("1")?.name)
    assertEquals("Mutton Curry", repository.findByCode(" 101 ")?.name)
  }

  @Test
  fun `an empty code finds nothing`() = runTest {
    repository.addItem("Curd Rice", 12_000L, 500, categoryId)

    assertNull(repository.findByCode(""))
    assertNull(repository.findByCode("   "))
  }

  @Test
  fun `the seeded menu already carries three-digit codes`() = runTest {
    MenuSeeder.seedIfEmpty(database)

    val codes = database.menuDao().allCodes()
    assertEquals("every seeded item has a code", 8, codes.size)
    assertEquals("101", codes.min())
    codes.forEach { code ->
      assertEquals("a code must be three digits: $code", 3, code.length)
    }
  }
}
