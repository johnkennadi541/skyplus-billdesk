package com.skyplus.billdesk.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Frozen bill header. Multiple rows sharing splitGroupId represent a split bill. */
@Entity(
    tableName = "bills",
    indices = [Index("orderId"), Index("createdAtEpochMillis"), Index("splitGroupId")]
)
data class BillEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val billNumber: String,
    val splitGroupId: String,
    val splitIndex: Int,
    val splitCount: Int,
    val createdAtEpochMillis: Long,
    val subtotalPaise: Long,
    val taxPaise: Long,
    val discountPaise: Long,
    val grandTotalPaise: Long,
    val paidPaise: Long = 0,
    val status: String = "OPEN"
)

@Entity(
    tableName = "bill_items",
    foreignKeys = [
        ForeignKey(entity = BillEntity::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index("billId"), Index("menuItemId")]
)
data class BillItemEntity(
    @PrimaryKey val id: String,
    val billId: String,
    val menuItemId: String,
    val nameSnapshot: String,
    val unitPricePaise: Long,
    val quantity: Int,
    val taxBasisPoints: Int,
    val taxPaise: Long,
    val lineTotalPaise: Long
)

@Entity(
    tableName = "bill_payments",
    foreignKeys = [
        ForeignKey(entity = BillEntity::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index("billId"), Index("paidAtEpochMillis")]
)
data class BillPaymentEntity(
    @PrimaryKey val id: String,
    val billId: String,
    /** CASH, UPI or CARD. */
    val mode: String,
    val amountPaise: Long,
    val paidAtEpochMillis: Long
)
