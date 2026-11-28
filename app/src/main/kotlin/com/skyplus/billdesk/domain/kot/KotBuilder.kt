package com.skyplus.billdesk.domain.kot

import androidx.room.Dao
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import kotlinx.coroutines.CancellationException

/** Input snapshot from the order screen; item IDs are stable UUID strings. */
data class OrderLineInput(
    val lineId: String,
    val itemId: String,
    val quantity: Int,
    val specialNote: String? = null
)

data class KotSlip(
    val orderId: String,
    val tableOrToken: String,
    val stationId: String,
    val stationName: String,
    val languageCode: String,
    val lines: List<KotLineItem>
)

data class KotLineItem(
    /** Localized name, or original menu name if translation is absent/unavailable. */
    val displayItemName: String,
    val fallbackOriginalName: String,
    val quantity: Int,
    /** Never suppress the original note when translation data is unavailable. */
    val specialNote: String?
)

/** Builds station-specific KOT data from persisted menu/station translation data. */
class KotBuilder(private val dao: KitchenPosDao) {
    /**
     * Splits active order inputs by the item's assigned station and uses that
     * station's language (`ta`, `hi`, `en`, or `ne`). Translation lookup failures
     * degrade to the original menu name; they never prevent KOT generation.
     */
    suspend fun buildStationKotSlips(
        orderId: String,
        tableOrToken: String,
        orderLines: List<OrderLineInput>
    ): List<KotSlip> {
        if (orderLines.isEmpty()) return emptyList()

        val stationsById = dao.getActiveStations().associateBy { it.id }
        val itemIds = orderLines.map { it.itemId }.distinct()
        val itemsById = dao.getMenuItemsByIds(itemIds).associateBy { it.id }
        val translations = try {
            dao.getTranslationsForItems(itemIds)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        val translationsByKey = translations.associateBy { it.menuItemId to it.languageTag }

        return orderLines.mapNotNull { line ->
            if (line.quantity <= 0) return@mapNotNull null
            val item = itemsById[line.itemId] ?: return@mapNotNull null
            val station = stationsById[item.stationId] ?: return@mapNotNull null
            val originalName = item.name
            val localizedName = translationsByKey[ item.id to station.languageTag ]
                ?.translatedName
                ?.takeIf(String::isNotBlank)
                ?: originalName

            station to KotLineItem(
                displayItemName = localizedName,
                fallbackOriginalName = originalName,
                quantity = line.quantity,
                specialNote = line.specialNote?.takeIf(String::isNotBlank)
            )
        }
            .groupBy(keySelector = { it.first.id }, valueTransform = { it })
            .values
            .map { stationLines ->
                val station = stationLines.first().first
                KotSlip(
                    orderId = orderId,
                    tableOrToken = tableOrToken,
                    stationId = station.id,
                    stationName = station.displayName,
                    languageCode = station.languageTag,
                    lines = stationLines.map { it.second }
                )
            }
            .sortedBy { it.stationId }
    }
}
