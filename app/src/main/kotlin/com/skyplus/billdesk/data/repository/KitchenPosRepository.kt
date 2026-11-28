package com.skyplus.billdesk.data.repository

import androidx.room.withTransaction
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.KitchenStationEntity
import com.skyplus.billdesk.data.local.entity.MenuCategoryEntity
import com.skyplus.billdesk.data.local.entity.MenuItemEntity
import com.skyplus.billdesk.data.local.entity.MenuItemTranslationEntity
import com.skyplus.billdesk.data.local.entity.OrderLineEntity
import com.skyplus.billdesk.data.local.entity.RestaurantOrderEntity
import com.skyplus.billdesk.data.local.entity.TableLeaseEntity
import com.skyplus.billdesk.domain.order.PosEventContract
import com.skyplus.billdesk.domain.order.PosEventType
import org.json.JSONObject
import java.util.UUID

class TableLeaseConflictException(tableNumber: String) :
    IllegalStateException("Table $tableNumber is currently leased by another device")

/** A short-lived optimistic lease projection. It is local-only until a transport is added. */
class TableLeaseService(
    private val database: KitchenPosDatabase,
    private val dao: KitchenPosDao,
    private val clockMillis: () -> Long = System::currentTimeMillis
) {
    suspend fun acquireOrRenew(tableNumber: String, deviceId: String): TableLeaseEntity =
        database.withTransaction {
            require(tableNumber.isNotBlank() && deviceId.isNotBlank())
            val now = clockMillis()
            val current = dao.activeTableLease(tableNumber, now)
            if (current != null && current.ownerDeviceId != deviceId) {
                throw TableLeaseConflictException(tableNumber)
            }
            val lease = TableLeaseEntity(
                tableNumber = tableNumber,
                ownerDeviceId = deviceId,
                leaseToken = current?.leaseToken ?: UUID.randomUUID().toString(),
                expiresAtEpochMillis = now + PosEventContract.TABLE_LEASE_MILLIS
            )
            dao.replaceTableLease(lease)
            lease
        }

    suspend fun assertOwned(tableNumber: String, deviceId: String): TableLeaseEntity =
        database.withTransaction {
            val lease = dao.activeTableLease(tableNumber, clockMillis())
                ?: throw TableLeaseConflictException(tableNumber)
            check(lease.ownerDeviceId == deviceId) { "Lease owner does not match this device" }
            lease
        }
}

/** Room is the source of truth; every mutation and its event append share a transaction. */
class KitchenPosRepository(
    private val database: KitchenPosDatabase,
    private val dao: KitchenPosDao,
    private val deviceId: String,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    private val leases = TableLeaseService(database, dao, clockMillis)

    init { require(deviceId.isNotBlank()) }

    suspend fun saveStation(station: KitchenStationEntity): KitchenStationEntity = database.withTransaction {
        require(station.languageTag in PosEventContract.supportedLanguages)
        require(station.displayName.isNotBlank() && station.code.isNotBlank())
        dao.appendNextEvent(deviceId, newId(), PosEventType.STATION_SAVED.wireName,
            "KITCHEN_STATION", station.id, clockMillis(), JSONObject()
                .put("id", station.id).put("code", station.code)
                .put("displayName", station.displayName).put("languageTag", station.languageTag)
                .put("sortOrder", station.sortOrder).toString())
        dao.upsertStations(listOf(station))
        station
    }

    suspend fun saveCategory(category: MenuCategoryEntity): MenuCategoryEntity = database.withTransaction {
        require(category.name.isNotBlank())
        dao.appendNextEvent(deviceId, newId(), PosEventType.CATEGORY_SAVED.wireName,
            "MENU_CATEGORY", category.id, clockMillis(), JSONObject()
                .put("id", category.id).put("name", category.name).put("sortOrder", category.sortOrder).toString())
        dao.upsertCategories(listOf(category))
        category
    }

    /** Saves menu item and all four required persisted KOT translations atomically. */
    suspend fun saveMenuItem(
        item: MenuItemEntity,
        translationsByLanguage: Map<String, String>
    ): MenuItemEntity = database.withTransaction {
        require(item.name.isNotBlank() && item.code.isNotBlank())
        require(item.pricePaise >= 0L)
        require(item.taxBasisPoints in 0..10_000)
        require(translationsByLanguage.keys.containsAll(PosEventContract.supportedLanguages)) {
            "Provide Tamil, Hindi, English, and Nepali translations"
        }
        val translations = PosEventContract.supportedLanguages.map { language ->
            val text = translationsByLanguage[language].orEmpty().trim()
            require(text.isNotEmpty()) { "Translation for $language must not be blank" }
            MenuItemTranslationEntity(item.id, language, text)
        }
        val payload = JSONObject().put("id", item.id).put("code", item.code)
            .put("name", item.name).put("categoryId", item.categoryId)
            .put("stationId", item.stationId).put("pricePaise", item.pricePaise)
            .put("taxBasisPoints", item.taxBasisPoints)
            .put("translations", JSONObject().apply {
                translations.forEach { put(it.languageTag, it.translatedName) }
            }).toString()
        dao.appendNextEvent(deviceId, newId(), PosEventType.MENU_ITEM_SAVED.wireName,
            "MENU_ITEM", item.id, clockMillis(), payload)
        dao.upsertMenuItems(listOf(item))
        dao.upsertTranslations(translations)
        item
    }

    suspend fun createOrder(
        orderId: String = newId(),
        orderType: String,
        tableNumber: String? = null
    ): RestaurantOrderEntity = database.withTransaction {
        require(orderType in setOf("DINE_IN", "TAKEAWAY"))
        if (orderType == "DINE_IN") {
            require(!tableNumber.isNullOrBlank()) { "A table is required for dine-in orders" }
            leases.acquireOrRenew(tableNumber!!, deviceId)
        }
        val now = clockMillis()
        val order = RestaurantOrderEntity(orderId, orderType, tableNumber, "OPEN", now, now)
        dao.appendNextEvent(deviceId, newId(), PosEventType.ORDER_CREATED.wireName,
            "ORDER", orderId, now, JSONObject().put("orderId", orderId)
                .put("orderType", orderType).put("tableNumber", tableNumber).toString())
        dao.insertOrder(order)
        order
    }

    suspend fun addItem(orderId: String, lineId: String = newId(), menuItemId: String,
                        quantity: Int, note: String = ""): OrderLineEntity = database.withTransaction {
        require(quantity > 0)
        val order = requireNotNull(dao.orderById(orderId)) { "Order not found" }
        check(order.status == "OPEN") { "Order is not open" }
        order.tableNumber?.let { leases.assertOwned(it, deviceId) }
        val item = requireNotNull(dao.getMenuItemsByIds(listOf(menuItemId)).firstOrNull()) { "Menu item not found" }
        require(item.isActive) { "Menu item is inactive" }
        val line = OrderLineEntity(lineId, orderId, item.id, item.stationId, item.name,
            item.pricePaise, quantity, note.trim())
        val now = clockMillis()
        dao.appendNextEvent(deviceId, newId(), PosEventType.ITEM_ADDED.wireName,
            "ORDER", orderId, now, JSONObject().put("lineId", lineId)
                .put("menuItemId", item.id).put("stationId", item.stationId)
                .put("name", item.name).put("quantity", quantity)
                .put("unitPricePaise", item.pricePaise).put("note", line.note).toString())
        dao.insertOrderLine(line)
        dao.upsertOrder(order.copy(updatedAtEpochMillis = now))
        line
    }

    suspend fun changeQuantity(lineId: String, newQuantity: Int): OrderLineEntity = database.withTransaction {
        require(newQuantity > 0) { "Use cancelItem to remove a line; quantity must stay positive" }
        val old = requireNotNull(dao.orderLineById(lineId)) { "Order line not found" }
        check(old.status == "ACTIVE") { "Order line is not active" }
        val order = requireNotNull(dao.orderById(old.orderId)) { "Order not found" }
        order.tableNumber?.let { leases.assertOwned(it, deviceId) }
        val now = clockMillis()
        val updated = old.copy(quantity = newQuantity)
        dao.appendNextEvent(deviceId, newId(), PosEventType.QUANTITY_CHANGED.wireName,
            "ORDER", order.id, now, JSONObject().put("lineId", lineId)
                .put("oldQuantity", old.quantity).put("newQuantity", newQuantity).toString())
        dao.upsertOrderLine(updated)
        dao.upsertOrder(order.copy(updatedAtEpochMillis = now))
        updated
    }

    suspend fun cancelItem(lineId: String): Unit = database.withTransaction {
        val line = requireNotNull(dao.orderLineById(lineId)) { "Order line not found" }
        check(line.status == "ACTIVE") { "Order line is not active" }
        val order = requireNotNull(dao.orderById(line.orderId)) { "Order not found" }
        order.tableNumber?.let { leases.assertOwned(it, deviceId) }
        val now = clockMillis()
        dao.appendNextEvent(deviceId, newId(), PosEventType.ITEM_CANCELLED.wireName,
            "ORDER", order.id, now, JSONObject().put("lineId", lineId).toString(),
            PosEventContract.CANCELLATION_PRIORITY)
        dao.markOrderLineCancelled(lineId)
        dao.upsertOrder(order.copy(updatedAtEpochMillis = now))
    }

    suspend fun cancelOrder(orderId: String): Unit = database.withTransaction {
        val order = requireNotNull(dao.orderById(orderId)) { "Order not found" }
        check(order.status == "OPEN") { "Order is not open" }
        order.tableNumber?.let { leases.assertOwned(it, deviceId) }
        val now = clockMillis()
        dao.appendNextEvent(deviceId, newId(), PosEventType.ORDER_CANCELLED.wireName,
            "ORDER", orderId, now, JSONObject().put("orderId", orderId).toString(),
            PosEventContract.CANCELLATION_PRIORITY)
        dao.cancelActiveOrderLines(orderId)
        dao.setOrderStatus(orderId, "CANCELLED", now)
    }

    suspend fun renewTableLease(tableNumber: String): TableLeaseEntity =
        leases.acquireOrRenew(tableNumber, deviceId)
}
