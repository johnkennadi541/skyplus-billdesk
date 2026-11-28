package com.skyplus.billdesk.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "kitchen_stations", indices = [Index(value = ["code"], unique = true)])
data class KitchenStationEntity(
    @PrimaryKey val id: String,
    val code: String,
    val displayName: String,
    val printerId: String? = null,
    val languageTag: String = "en",
    val sortOrder: Int = 0,
    val averagePrepSeconds: Int = 600,
    val activeStaffCount: Int = 1,
    val isActive: Boolean = true
)

@Entity(tableName = "menu_categories", indices = [Index("sortOrder")])
data class MenuCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val isActive: Boolean = true
)

@Entity(
    tableName = "menu_items",
    foreignKeys = [
        ForeignKey(
            entity = MenuCategoryEntity::class,
            parentColumns = ["id"], childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = KitchenStationEntity::class,
            parentColumns = ["id"], childColumns = ["stationId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("categoryId"), Index("stationId"), Index(value = ["code"], unique = true)]
)
data class MenuItemEntity(
    @PrimaryKey val id: String,
    val code: String,
    val name: String,
    val categoryId: String,
    val stationId: String,
    val pricePaise: Long,
    /** Store basis points (e.g. 500 = 5.00%) to avoid floating-point tax values. */
    val taxBasisPoints: Int = 0,
    val isActive: Boolean = true,
    val updatedAtEpochMillis: Long
)

@Entity(
    tableName = "menu_item_translations",
    primaryKeys = ["menuItemId", "languageTag"],
    foreignKeys = [
        ForeignKey(
            entity = MenuItemEntity::class,
            parentColumns = ["id"], childColumns = ["menuItemId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("languageTag")]
)
data class MenuItemTranslationEntity(
    val menuItemId: String,
    /** BCP-47 tags: ta, hi, en, ne. */
    val languageTag: String,
    val translatedName: String
)

@Entity(tableName = "restaurant_orders", indices = [Index("tableNumber"), Index("status")])
data class RestaurantOrderEntity(
    @PrimaryKey val id: String,
    val orderType: String,
    val tableNumber: String? = null,
    val status: String = "OPEN",
    val openedAtEpochMillis: Long,
    val updatedAtEpochMillis: Long
)

@Entity(
    tableName = "order_lines",
    foreignKeys = [
        ForeignKey(
            entity = RestaurantOrderEntity::class,
            parentColumns = ["id"], childColumns = ["orderId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = MenuItemEntity::class,
            parentColumns = ["id"], childColumns = ["menuItemId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = KitchenStationEntity::class,
            parentColumns = ["id"], childColumns = ["stationId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("orderId"), Index("menuItemId"), Index("stationId")]
)
data class OrderLineEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val menuItemId: String,
    val stationId: String,
    /** Snapshot fields ensure menu edits do not rewrite an existing order/KOT. */
    val itemNameSnapshot: String,
    val unitPricePaise: Long,
    val quantity: Int,
    val note: String = "",
    val status: String = "ACTIVE"
)

@Entity(
    tableName = "kot_tickets",
    foreignKeys = [
        ForeignKey(
            entity = RestaurantOrderEntity::class,
            parentColumns = ["id"], childColumns = ["orderId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = KitchenStationEntity::class,
            parentColumns = ["id"], childColumns = ["stationId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("orderId"), Index("stationId"), Index("status")]
)
data class KotTicketEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val stationId: String,
    val status: String = "QUEUED",
    val createdAtEpochMillis: Long,
    val printerStatus: String = "PENDING"
)

@Entity(
    tableName = "kot_ticket_lines",
    foreignKeys = [
        ForeignKey(
            entity = KotTicketEntity::class,
            parentColumns = ["id"], childColumns = ["kotTicketId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = OrderLineEntity::class,
            parentColumns = ["id"], childColumns = ["orderLineId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("kotTicketId"), Index("orderLineId")]
)
data class KotTicketLineEntity(
    @PrimaryKey val id: String,
    val kotTicketId: String,
    val orderLineId: String,
    val itemNameSnapshot: String,
    val quantity: Int,
    val note: String = ""
)

/**
 * Append-only local event stream. Sequence is monotonically allocated per device;
 * consumers deduplicate by eventId and order each device stream by sequence.
 * Payload is versioned JSON owned by the domain event serializer.
 */
@Entity(
    tableName = "event_log",
    primaryKeys = ["deviceId", "sequence"],
    indices = [Index(value = ["eventId"], unique = true), Index("aggregateId"), Index("priority", "occurredAtEpochMillis")]
)
data class EventLogEntity(
    val deviceId: String,
    val sequence: Long,
    val eventId: String,
    val eventType: String,
    val aggregateType: String,
    val aggregateId: String,
    val occurredAtEpochMillis: Long,
    val payloadJson: String,
    /** Cancellation events use a higher number; resolve same-aggregate conflicts first. */
    val priority: Int = 0,
    val schemaVersion: Int = 1
)

@Entity(tableName = "device_sequences")
data class DeviceSequenceEntity(
    @PrimaryKey val deviceId: String,
    val nextSequence: Long = 0
)

/** A short-lived local projection of a table lease; lease expires after 10 seconds. */
@Entity(tableName = "table_leases", indices = [Index("expiresAtEpochMillis")])
data class TableLeaseEntity(
    @PrimaryKey val tableNumber: String,
    val ownerDeviceId: String,
    val leaseToken: String,
    val expiresAtEpochMillis: Long
)
