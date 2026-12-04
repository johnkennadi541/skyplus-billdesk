package com.skyplus.billdesk.data

import androidx.room.withTransaction
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.MenuItemEntity

/**
 * Menu items and their three-digit codes.
 *
 * A cashier does not read a menu during a rush, they type. "101" is faster and less
 * error-prone than tapping through categories, so every item carries a short numeric
 * code, and the code is the fastest way to put something on a bill.
 *
 * Codes start at 101 and move up. Three digits is deliberate: it fits a thumb, it is
 * short enough to say out loud, and 900 codes is far more than a kitchen needs. When
 * the numbers run past 999 the next code is simply the next free number, still three
 * digits, and the unique index on `menu_items.code` refuses a duplicate rather than
 * letting two items share a number.
 */
class MenuRepository(private val database: AppDatabase) {

  /** Adds an item with the next free code. Returns the item id and the code it was given. */
  suspend fun addItem(
    name: String,
    pricePaise: Long,
    taxPercentHundredths: Long = 0,
    categoryId: Long,
  ): Pair<Long, String> = database.withTransaction {
    require(name.isNotBlank()) { "An item needs a name" }
    require(pricePaise >= 0) { "Price must not be negative" }

    val code = nextCode()
    val id =
      database
        .menuDao()
        .insertMenuItem(
          MenuItemEntity(
            code = code,
            name = name.trim(),
            categoryId = categoryId,
            pricePaise = pricePaise,
            taxPercentHundredths = taxPercentHundredths,
          ),
        )
    id to code
  }

  /**
   * The next free code. Numeric codes only: anything that is not a number was made by
   * an older version of the app and is left alone rather than renumbered, because a
   * bill printed last month still shows the old code.
   */
  suspend fun nextCode(): String {
    val used = database.menuDao().allCodes().mapNotNull { it.toIntOrNull() }.toSet()
    var candidate = FIRST_CODE
    while (candidate in used) candidate++
    return candidate.toString().padStart(3, '0')
  }

  /**
   * The item a cashier means when they type [code]. Null when nothing matches.
   *
   * The whole code is required: "1" is not "101". Guessing would put the wrong dish
   * on a bill, and a wrong bill costs more than typing two more digits.
   */
  /** Every item, active or not, for the menu screen. */
  suspend fun allItems(): List<MenuItemEntity> = database.menuDao().allMenuItems()

  /**
   * Edits an item. Past bills are untouched on purpose: each bill carries its own copy
   * of the name and price it was sold at, so a price change today cannot rewrite the
   * takings of last week.
   */
  suspend fun updateItem(
    id: Long,
    name: String,
    pricePaise: Long,
    taxPercentHundredths: Long,
    isActive: Boolean,
  ) {
    require(name.isNotBlank()) { "An item needs a name" }
    require(pricePaise >= 0) { "Price must not be negative" }
    database
      .menuDao()
      .updateItem(
        id = id,
        name = name.trim(),
        pricePaise = pricePaise,
        taxPercentHundredths = taxPercentHundredths.coerceIn(0, 10_000),
        isActive = isActive,
      )
  }

  suspend fun findByCode(code: String): MenuItemEntity? {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return null
    return database.menuDao().byCode(trimmed)
  }

  companion object {
    const val FIRST_CODE = 101
  }
}
