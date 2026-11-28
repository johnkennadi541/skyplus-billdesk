package com.skyplus.billdesk.domain.order

/** Persisted event type names are part of the local sync contract; do not rename casually. */
enum class PosEventType(val wireName: String, val priority: Int = 0) {
    STATION_SAVED("STATION_SAVED"),
    CATEGORY_SAVED("CATEGORY_SAVED"),
    MENU_ITEM_SAVED("MENU_ITEM_SAVED"),
    ORDER_CREATED("ORDER_CREATED"),
    ITEM_ADDED("ITEM_ADDED"),
    QUANTITY_CHANGED("QUANTITY_CHANGED"),
    ORDER_CANCELLED("ORDER_CANCELLED", priority = 100),
    ITEM_CANCELLED("ITEM_CANCELLED", priority = 100)
}

object PosEventContract {
    const val SCHEMA_VERSION = 1
    const val TABLE_LEASE_MILLIS = 10_000L
    const val CANCELLATION_PRIORITY = 100
    val supportedLanguages = setOf("ta", "hi", "en", "ne")
}
