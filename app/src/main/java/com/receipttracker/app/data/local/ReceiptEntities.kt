package com.receipttracker.app.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

@Entity(
    tableName = "receipts",
    indices = [Index("purchaseDate")]
)
data class ReceiptEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val storeName: String,
    val storeAddress: String? = null,
    val purchaseDate: String,
    val currency: String = "USD",
    val subtotalCents: Long? = null,
    val taxCents: Long = 0L,
    val discountsCents: Long = 0L,
    val totalCents: Long = 0L,
    val imagePathsJson: String = "[]",
    val notes: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
) {
    fun imagePaths(): List<String> = runCatching { decodeImagePaths(imagePathsJson) }.getOrDefault(emptyList())

    companion object {
        fun encodeImagePaths(paths: List<String>): String = Json.encodeToString(paths)

        fun decodeImagePaths(json: String): List<String> = Json.decodeFromString(json)
    }
}

@Entity(
    tableName = "line_items",
    foreignKeys = [
        ForeignKey(
            entity = ReceiptEntity::class,
            parentColumns = ["id"],
            childColumns = ["receiptId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("receiptId"),
        Index("category")
    ]
)
data class LineItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val receiptId: Long = 0L,
    val rawText: String = "",
    val name: String,
    val quantity: Double = 1.0,
    val unit: String? = null,
    val unitPriceCents: Long? = null,
    val totalPriceCents: Long,
    val category: String
)

data class ReceiptWithItems(
    @Embedded val receipt: ReceiptEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "receiptId"
    )
    val items: List<LineItemEntity>
)
