package com.skyplus.billdesk.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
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

@Dao
abstract class KitchenPosDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun appendEvent(event: EventLogEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertSequenceIfMissing(row: DeviceSequenceEntity)

    @Query("UPDATE device_sequences SET nextSequence = nextSequence + 1 WHERE deviceId = :deviceId")
    protected abstract suspend fun incrementSequence(deviceId: String)

    @Query("SELECT nextSequence FROM device_sequences WHERE deviceId = :deviceId")
    protected abstract suspend fun readSequence(deviceId: String): Long

    @Transaction
    open suspend fun appendNextEvent(
        deviceId: String,
        eventId: String,
        eventType: String,
        aggregateType: String,
        aggregateId: String,
        occurredAtEpochMillis: Long,
        payloadJson: String,
        priority: Int = 0
    ): EventLogEntity {
        require(deviceId.isNotBlank())
        require(eventId.isNotBlank())
        insertSequenceIfMissing(DeviceSequenceEntity(deviceId = deviceId))
        incrementSequence(deviceId)
        val sequence = readSequence(deviceId)
        return EventLogEntity(
            deviceId = deviceId,
            sequence = sequence,
            eventId = eventId,
            eventType = eventType,
            aggregateType = aggregateType,
            aggregateId = aggregateId,
            occurredAtEpochMillis = occurredAtEpochMillis,
            payloadJson = payloadJson,
            priority = priority
        ).also { appendEvent(it) }
    }

    @Upsert abstract suspend fun upsertStations(stations: List<KitchenStationEntity>)
    @Upsert abstract suspend fun upsertCategories(categories: List<MenuCategoryEntity>)
    @Upsert abstract suspend fun upsertMenuItems(items: List<MenuItemEntity>)
    @Upsert abstract suspend fun upsertTranslations(translations: List<MenuItemTranslationEntity>)
    @Upsert abstract suspend fun upsertOrder(order: RestaurantOrderEntity)
    @Upsert abstract suspend fun upsertOrderLine(line: OrderLineEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertStation(station: KitchenStationEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertCategory(category: MenuCategoryEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertMenuItem(item: MenuItemEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertTranslation(translation: MenuItemTranslationEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertOrder(order: RestaurantOrderEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertOrderLine(line: OrderLineEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertKotTicket(ticket: KotTicketEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertKotTicketLines(lines: List<KotTicketLineEntity>)

    @Query("SELECT * FROM kitchen_stations WHERE isActive = 1 ORDER BY sortOrder ASC") abstract suspend fun getActiveStations(): List<KitchenStationEntity>
    @Query("SELECT * FROM kitchen_stations WHERE id = :id LIMIT 1") abstract suspend fun stationById(id: String): KitchenStationEntity?
    @Query("SELECT * FROM menu_categories WHERE isActive = 1 ORDER BY sortOrder, name") abstract suspend fun activeCategories(): List<MenuCategoryEntity>
    @Query("SELECT * FROM menu_categories WHERE id = :id LIMIT 1") abstract suspend fun categoryById(id: String): MenuCategoryEntity?
    @Query("SELECT * FROM menu_items WHERE isActive = 1 AND categoryId = :categoryId ORDER BY name") abstract suspend fun activeMenuItems(categoryId: String): List<MenuItemEntity>
    @Query("SELECT * FROM menu_items WHERE isActive = 1 ORDER BY name") abstract suspend fun allActiveMenuItems(): List<MenuItemEntity>
    @Query("SELECT * FROM menu_items WHERE id IN (:itemIds)") abstract suspend fun getMenuItemsByIds(itemIds: List<String>): List<MenuItemEntity>
    @Query("SELECT * FROM menu_item_translations WHERE menuItemId IN (:itemIds)") abstract suspend fun getTranslationsForItems(itemIds: List<String>): List<MenuItemTranslationEntity>
    @Query("SELECT translatedName FROM menu_item_translations WHERE menuItemId = :menuItemId AND languageTag = :languageTag LIMIT 1") abstract suspend fun translatedName(menuItemId: String, languageTag: String): String?

    @Query("SELECT * FROM restaurant_orders WHERE id = :orderId LIMIT 1") abstract suspend fun orderById(orderId: String): RestaurantOrderEntity?
    @Query("SELECT * FROM order_lines WHERE id = :lineId LIMIT 1") abstract suspend fun orderLineById(lineId: String): OrderLineEntity?
    @Query("SELECT * FROM order_lines WHERE orderId = :orderId AND status = 'ACTIVE' ORDER BY rowid") abstract suspend fun activeOrderLines(orderId: String): List<OrderLineEntity>
    @Query("UPDATE restaurant_orders SET status = :status, updatedAtEpochMillis = :updatedAt WHERE id = :orderId") abstract suspend fun setOrderStatus(orderId: String, status: String, updatedAt: Long)
    @Query("UPDATE order_lines SET status = 'CANCELLED' WHERE orderId = :orderId AND status = 'ACTIVE'") abstract suspend fun cancelActiveOrderLines(orderId: String)
    @Query("UPDATE order_lines SET status = 'CANCELLED' WHERE id = :lineId AND status = 'ACTIVE'") abstract suspend fun markOrderLineCancelled(lineId: String)

    @Query("SELECT * FROM kot_tickets WHERE orderId = :orderId ORDER BY createdAtEpochMillis") abstract suspend fun kotTickets(orderId: String): List<KotTicketEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun replaceTableLease(lease: TableLeaseEntity)
    @Query("SELECT * FROM table_leases WHERE tableNumber = :tableNumber AND expiresAtEpochMillis > :nowEpochMillis LIMIT 1") abstract suspend fun activeTableLease(tableNumber: String, nowEpochMillis: Long): TableLeaseEntity?
    @Query("DELETE FROM table_leases WHERE expiresAtEpochMillis <= :nowEpochMillis") abstract suspend fun purgeExpiredLeases(nowEpochMillis: Long)
    @Query("SELECT * FROM event_log WHERE deviceId = :deviceId ORDER BY sequence LIMIT :limit") abstract suspend fun eventsForDevice(deviceId: String, limit: Int): List<EventLogEntity>
    @Query("SELECT * FROM event_log WHERE aggregateId = :aggregateId ORDER BY priority DESC, occurredAtEpochMillis, deviceId, sequence") abstract suspend fun eventsForAggregate(aggregateId: String): List<EventLogEntity>
}
