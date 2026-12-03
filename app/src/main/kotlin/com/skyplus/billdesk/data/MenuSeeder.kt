package com.skyplus.billdesk.data

import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import com.skyplus.billdesk.data.db.entity.MenuItemEntity

/**
 * The starter menu a fresh till opens with.
 *
 * A billing app that opens to an empty screen is a billing app the owner has to
 * configure before they can sell anything. These are placeholders the owner edits;
 * seeding only happens when there are no categories at all, so it can never
 * overwrite a real menu.
 */
object MenuSeeder {

  suspend fun seedIfEmpty(database: AppDatabase) {
    val menuDao = database.menuDao()
    if (menuDao.activeCategories().isNotEmpty()) return

    val starters = menuDao.insertCategory(CategoryEntity(name = "Starter", sortOrder = 1))
    val mains = menuDao.insertCategory(CategoryEntity(name = "Main Course", sortOrder = 2))
    val beverages = menuDao.insertCategory(CategoryEntity(name = "Beverages", sortOrder = 3))
    val combos = menuDao.insertCategory(CategoryEntity(name = "Combos", sortOrder = 4))

    val items =
      listOf(
        MenuItemEntity(code = "S01", name = "Gobi 65", categoryId = starters, pricePaise = 16_000L, taxPercentHundredths = 500),
        MenuItemEntity(code = "S02", name = "Paneer Tikka", categoryId = starters, pricePaise = 22_000L, taxPercentHundredths = 500),
        MenuItemEntity(code = "M01", name = "Chicken Biryani", categoryId = mains, pricePaise = 28_000L, taxPercentHundredths = 500),
        MenuItemEntity(code = "M02", name = "Veg Meals", categoryId = mains, pricePaise = 18_000L, taxPercentHundredths = 500),
        MenuItemEntity(code = "M03", name = "Mutton Curry", categoryId = mains, pricePaise = 32_000L, taxPercentHundredths = 500),
        MenuItemEntity(code = "B01", name = "Filter Coffee", categoryId = beverages, pricePaise = 4_000L, taxPercentHundredths = 500),
        MenuItemEntity(code = "B02", name = "Fresh Lime Soda", categoryId = beverages, pricePaise = 6_000L, taxPercentHundredths = 1200),
        MenuItemEntity(code = "C01", name = "Meals + Coffee", categoryId = combos, pricePaise = 21_000L, taxPercentHundredths = 500),
      )
    items.forEach { menuDao.insertMenuItem(it) }
  }
}
