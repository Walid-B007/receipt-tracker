package com.receipttracker.app.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class ReceiptExtractionResult(
    val storeName: String = "",
    val storeAddress: String? = null,
    val purchaseDate: String? = null,
    val currency: String = "",
    @Serializable(with = LenientNumberSerializer::class)
    val subtotal: Double? = null,
    @Serializable(with = LenientNumberSerializer::class)
    val tax: Double = 0.0,
    @Serializable(with = LenientNumberSerializer::class)
    val discounts: Double = 0.0,
    @Serializable(with = LenientNumberSerializer::class)
    val total: Double = 0.0,
    val items: List<ExtractedLineItem> = emptyList(),
    val notes: String? = null,
    /** True when the model stopped mid-answer and only the complete items were recovered. */
    @Transient
    val isPartial: Boolean = false
)

@Serializable
data class ExtractedLineItem(
    val rawText: String = "",
    val name: String = "",
    @Serializable(with = LenientNumberSerializer::class)
    val quantity: Double = 1.0,
    val unit: String? = null,
    @Serializable(with = LenientNumberSerializer::class)
    val unitPrice: Double? = null,
    @Serializable(with = LenientNumberSerializer::class)
    val totalPrice: Double = 0.0,
    val category: String = GroceryCategory.OTHER.name
)

data class ReconciliationReport(
    val itemsSumCents: Long,
    val expectedTotalCents: Long,
    val receiptTotalCents: Long,
    val deltaCents: Long,
    val isBalanced: Boolean,
    val warnings: List<String>,
    /** Prices already contain the tax (VAT-style receipts), so tax is not added on top. */
    val isTaxIncluded: Boolean = false
)

/**
 * Small local models often write numbers as text ("$3.49", "12,50", "2 ea"). One such value should
 * not make the whole receipt unreadable, so numbers are read through [MoneyUtils.parseDecimal].
 */
object LenientNumberSerializer : KSerializer<Double> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("LenientNumber", PrimitiveKind.DOUBLE)

    override fun deserialize(decoder: Decoder): Double {
        val element = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return decoder.decodeDouble()
        val primitive = element as? JsonPrimitive ?: return 0.0
        val number = if (primitive.isString) {
            MoneyUtils.parseDecimal(primitive.content)?.toDouble()
        } else {
            primitive.content.toDoubleOrNull()
        }
        return number?.takeIf { it.isFinite() } ?: 0.0
    }

    override fun serialize(encoder: Encoder, value: Double) = encoder.encodeDouble(value)
}
