package com.skyplus.billdesk.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    /** Call inside the same transaction that inserts the event. */
    @Transaction
    open suspend fun allocateNextSequence(deviceId: String): Long {
        require(deviceId.isNotBlank())
        insertSequenceIfMissing(DeviceSequenceEntity(deviceId = deviceId))
        incrementSequence(deviceId)
        return readSequence(deviceId)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertStation(station: KitchenStationEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCategory(category: MenuCategoryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertMenuItem(item: MenuItemEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertTranslation(translation: MenuItemTranslationEntity)

    @Query("SELECT * FROM kitchen_stations WHERE isActive = 1 ORDER BY displayName")
    abstract suspend fun activeStations(): List<KitchenStationEntity>

    @Query("SELECT * FROM menu_categories WHERE isActive = 1 ORDER BY sortOrder, name")
    abstract suspend fun activeCategories(): List<MenuCategoryEntity>

    @Query("SELECT * FROM menu_items WHERE isActive = 1 AND categoryId = :categoryId ORDER BY name")
    abstract suspend fun activeMenuItems(categoryId: String): List<MenuItemEntity>

    @Query("SELECT translatedName FROM menu_item_translations WHERE menuItemId = :menuItemId AND languageTag = :languageTag LIMIT 1")
    abstract suspend fun translatedName(menuItemId: String, languageTag: String): String?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertOrder(order: RestaurantOrderEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertOrderLine(line: OrderLineEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertKotTicket(ticket: KotTicketEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertKotTicketLines(lines: List<KotTicketLineEntity>)

    @Query("SELECT * FROM order_lines WHERE orderId = :orderId AND status = 'ACTIVE' ORDER BY rowid")
    abstract suspend fun activeOrderLines(orderId: String): List<OrderLineEntity>

    @Query("SELECT * FROM kot_tickets WHERE orderId = :orderId ORDER BY createdAtEpochMillis")
    abstract suspend fun kotTickets(orderId: String): List<KotTicketEntity>

    /** Cancellation is recorded as an event; this projection is marked, never deleted. */
    @Query("UPDATE order_lines SET status = 'CANCELLED' WHERE id = :lineId")
    abstract suspend fun markOrderLineCancelled(lineId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun replaceTableLease(lease: TableLeaseEntity)

    @Query("SELECT * FROM table_leases WHERE tableNumber = :tableNumber AND expiresAtEpochMillis > :nowEpochMillis LIMIT 1")
    abstract suspend fun activeTableLease(tableNumber: String, nowEpochMillis: Long): TableLeaseEntity?

    @Query("DELETE FROM table_leases WHERE expiresAtEpochMillis <= :nowEpochMillis")
    abstract suspend fun purgeExpiredLeases(nowEpochMillis: Long)

    @Query("SELECT * FROM event_log WHERE deviceId = :deviceId ORDER BY sequence LIMIT :limit")
    abstract suspend fun eventsForDevice(deviceId: String, limit: Int): List<EventLogEntity>

    @Query("SELECT * FROM event_log WHERE aggregateId = :aggregateId ORDER BY priority DESC, occurredAtEpochMillis, deviceId, sequence")
    abstract suspend fun eventsForAggregate(aggregateId: String): List<EventLogEntity>
}
