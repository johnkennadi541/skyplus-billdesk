package com.skyplus.billdesk.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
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

@Dao
abstract class KitchenPosDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun appendEvent(event: EventLogEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) protected abstract suspend fun insertSequenceIfMissing(row: DeviceSequenceEntity)
    @Query("UPDATE device_sequences SET nextSequence = nextSequence + 1 WHERE deviceId = :deviceId") protected abstract suspend fun incrementSequence(deviceId: String)
    @Query("SELECT nextSequence FROM device_sequences WHERE deviceId = :deviceId") protected abstract suspend fun readSequence(deviceId: String): Long

    @Transaction
    open suspend fun appendNextEvent(deviceId: String, eventId: String, eventType: String, aggregateType: String,
        aggregateId: String, occurredAtEpochMillis: Long, payloadJson: String, priority: Int = 0): EventLogEntity {
        require(deviceId.isNotBlank() && eventId.isNotBlank())
        insertSequenceIfMissing(DeviceSequenceEntity(deviceId = deviceId))
        incrementSequence(deviceId)
        return EventLogEntity(deviceId, readSequence(deviceId), eventId, eventType, aggregateType,
            aggregateId, occurredAtEpochMillis, payloadJson, priority).also { appendEvent(it) }
    }

    /** Remote events are inserted at their original (deviceId, sequence); never updated or deleted. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertRemoteEvent(event: EventLogEntity): Long
    @Query("INSERT OR IGNORE INTO device_sequences(deviceId, nextSequence) VALUES(:deviceId, :sequence)") protected abstract suspend fun ensureRemoteSequence(deviceId: String, sequence: Long)
    @Query("UPDATE device_sequences SET nextSequence = CASE WHEN nextSequence < :sequence THEN :sequence ELSE nextSequence END WHERE deviceId = :deviceId") protected abstract suspend fun advanceRemoteSequence(deviceId: String, sequence: Long)
    @Transaction
    open suspend fun appendRemoteEvent(event: EventLogEntity): Boolean {
        require(event.deviceId.isNotBlank() && event.sequence > 0 && event.eventId.isNotBlank())
        val inserted = insertRemoteEvent(event) != -1L
        ensureRemoteSequence(event.deviceId, event.sequence)
        advanceRemoteSequence(event.deviceId, event.sequence)
        return inserted
    }

    @Query("SELECT * FROM event_log ORDER BY deviceId, sequence LIMIT :limit") abstract suspend fun allEvents(limit: Int): List<EventLogEntity>
    @Query("SELECT * FROM event_log WHERE deviceId = :deviceId ORDER BY sequence") abstract suspend fun eventsForDevice(deviceId: String): List<EventLogEntity>
    @Query("SELECT * FROM event_log WHERE deviceId = :deviceId ORDER BY sequence LIMIT :limit") abstract suspend fun eventsForDevice(deviceId: String, limit: Int): List<EventLogEntity>
    @Query("SELECT * FROM event_log WHERE aggregateId = :aggregateId ORDER BY priority DESC, occurredAtEpochMillis, deviceId, sequence") abstract suspend fun eventsForAggregate(aggregateId: String): List<EventLogEntity>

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
    @Query("SELECT * FROM restaurant_orders WHERE status = 'OPEN' ORDER BY openedAtEpochMillis DESC") abstract suspend fun openOrders(): List<RestaurantOrderEntity>
    @Query("SELECT * FROM order_lines WHERE id = :lineId LIMIT 1") abstract suspend fun orderLineById(lineId: String): OrderLineEntity?
    @Query("SELECT * FROM order_lines WHERE orderId = :orderId AND status = 'ACTIVE' ORDER BY rowid") abstract suspend fun activeOrderLines(orderId: String): List<OrderLineEntity>
    @Query("SELECT * FROM order_lines WHERE orderId = :orderId ORDER BY rowid") abstract suspend fun allOrderLines(orderId: String): List<OrderLineEntity>
    @Query("UPDATE restaurant_orders SET status = :status, updatedAtEpochMillis = :updatedAt WHERE id = :orderId") abstract suspend fun setOrderStatus(orderId: String, status: String, updatedAt: Long)
    @Query("UPDATE order_lines SET status = 'CANCELLED' WHERE orderId = :orderId AND status = 'ACTIVE'") abstract suspend fun cancelActiveOrderLines(orderId: String)
    @Query("UPDATE order_lines SET status = 'CANCELLED' WHERE id = :lineId AND status = 'ACTIVE'") abstract suspend fun markOrderLineCancelled(lineId: String)
    @Query("SELECT * FROM kot_tickets WHERE orderId = :orderId ORDER BY createdAtEpochMillis") abstract suspend fun kotTickets(orderId: String): List<KotTicketEntity>

    @Upsert abstract suspend fun upsertTableLease(lease: TableLeaseEntity)
    @Query("SELECT * FROM table_leases") abstract suspend fun allTableLeases(): List<TableLeaseEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun replaceTableLease(lease: TableLeaseEntity)
    @Query("SELECT * FROM table_leases WHERE tableNumber = :tableNumber AND expiresAtEpochMillis > :nowEpochMillis LIMIT 1") abstract suspend fun activeTableLease(tableNumber: String, nowEpochMillis: Long): TableLeaseEntity?
    @Query("DELETE FROM table_leases WHERE expiresAtEpochMillis <= :nowEpochMillis") abstract suspend fun purgeExpiredLeases(nowEpochMillis: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertBill(bill: BillEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertBillItems(items: List<BillItemEntity>)
    @Insert(onConflict = OnConflictStrategy.ABORT) abstract suspend fun insertPayment(payment: BillPaymentEntity)
    @Query("SELECT * FROM bills WHERE id = :billId LIMIT 1") abstract suspend fun billById(billId: String): BillEntity?
    @Query("SELECT * FROM bills WHERE status != 'VOID' ORDER BY createdAtEpochMillis DESC") abstract suspend fun allBills(): List<BillEntity>
    @Query("SELECT * FROM bill_items WHERE billId = :billId") abstract suspend fun billItems(billId: String): List<BillItemEntity>
    @Query("SELECT * FROM bill_payments WHERE billId = :billId ORDER BY paidAtEpochMillis") abstract suspend fun billPayments(billId: String): List<BillPaymentEntity>
    @Query("UPDATE bills SET paidPaise = :paidPaise, status = :status WHERE id = :billId") abstract suspend fun updateBillPaymentState(billId: String, paidPaise: Long, status: String)
    @Query("SELECT * FROM bills WHERE createdAtEpochMillis >= :startMillis AND createdAtEpochMillis < :endMillis AND status != 'VOID'") abstract suspend fun billsInRange(startMillis: Long, endMillis: Long): List<BillEntity>
    @Query("SELECT bi.nameSnapshot AS itemName, SUM(bi.quantity) AS quantity, SUM(bi.lineTotalPaise) AS amountPaise FROM bill_items bi INNER JOIN bills b ON b.id = bi.billId WHERE b.createdAtEpochMillis >= :startMillis AND b.createdAtEpochMillis < :endMillis AND b.status != 'VOID' GROUP BY bi.menuItemId, bi.nameSnapshot ORDER BY amountPaise DESC") abstract suspend fun itemSales(startMillis: Long, endMillis: Long): List<ItemSalesRow>
    @Query("SELECT * FROM event_log WHERE eventType IN ('ORDER_CANCELLED', 'ITEM_CANCELLED') ORDER BY occurredAtEpochMillis DESC") abstract suspend fun cancellationEvents(): List<EventLogEntity>
}

data class ItemSalesRow(val itemName: String, val quantity: Long, val amountPaise: Long)
