package com.receipttracker.app.data

import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ProductCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

@Serializable
data class ReceiptExportEnvelope(
    val exportedAt: String,
    val schemaVersion: Int = 2,
    val receiptCount: Int,
    val receipts: List<ExportedReceipt>
)

@Serializable
data class ExportedReceipt(
    val id: Long,
    val purchaseDate: String,
    val storeName: String,
    /** One name for all spellings of the same shop. */
    val store: String,
    val storeAddress: String? = null,
    val currency: String,
    val subtotal: Double? = null,
    val tax: Double,
    val discounts: Double,
    val total: Double,
    val notes: String? = null,
    val items: List<ExportedLineItem>
)

@Serializable
data class ExportedLineItem(
    val id: Long,
    val rawText: String,
    val name: String,
    val quantity: Double,
    val unit: String? = null,
    val unitPrice: Double? = null,
    val totalPrice: Double,
    val category: String,
    val product: String,
    val productType: String? = null,
    val packSize: String? = null
)

object ReceiptExporter {
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private val FORMULA_STARTERS = setOf('=', '+', '-', '@')

    const val CSV_HEADER =
        "receipt_id,purchase_date,store_name,currency,category,item_name,raw_text,quantity,unit,unit_price,line_total,receipt_tax,receipt_discounts,receipt_total,store,product,product_type,pack_size"

    /** CSV with a byte order mark, without which Excel garbles accents such as "Crème fraîche". */
    fun toCsvFile(catalog: ProductCatalog): String = "\uFEFF" + toCsv(catalog)

    fun toCsv(catalog: ProductCatalog): String {
        val sb = StringBuilder()
        sb.appendLine(CSV_HEADER)
        catalog.receipts.forEach { entry ->
            val r = entry.receipt
            val store = catalog.storeName(entry)
            if (entry.items.isEmpty()) {
                sb.appendLine(formatRow(r, store, null, null))
            } else {
                entry.items.forEach { item ->
                    sb.appendLine(formatRow(r, store, item, catalog.productFor(r.storeName, item)))
                }
            }
        }
        return sb.toString()
    }

    fun toJson(
        catalog: ProductCatalog,
        exportedAtIso: String = Instant.now().toString()
    ): String {
        val envelope = ReceiptExportEnvelope(
            exportedAt = exportedAtIso,
            receiptCount = catalog.receipts.size,
            receipts = catalog.receipts.map { entry ->
                val r = entry.receipt
                ExportedReceipt(
                    id = r.id,
                    purchaseDate = r.purchaseDate,
                    storeName = r.storeName,
                    store = catalog.storeName(entry),
                    storeAddress = r.storeAddress,
                    currency = r.currency,
                    subtotal = r.subtotalCents?.let { MoneyUtils.centsToDollars(it) },
                    tax = MoneyUtils.centsToDollars(r.taxCents),
                    discounts = MoneyUtils.centsToDollars(r.discountsCents),
                    total = MoneyUtils.centsToDollars(r.totalCents),
                    notes = r.notes,
                    items = entry.items.map { item ->
                        val product = catalog.productFor(r.storeName, item)
                        ExportedLineItem(
                            id = item.id,
                            rawText = item.rawText,
                            name = item.name,
                            quantity = item.quantity,
                            unit = item.unit,
                            unitPrice = item.unitPriceCents?.let { MoneyUtils.centsToDollars(it) },
                            totalPrice = MoneyUtils.centsToDollars(item.totalPriceCents),
                            category = item.category,
                            product = product?.name ?: item.name,
                            productType = product?.kind?.displayName,
                            packSize = product?.size?.label
                        )
                    }
                )
            }
        )
        return prettyJson.encodeToString(envelope)
    }

    private fun formatRow(receipt: ReceiptEntity, store: String, item: LineItemEntity?, product: Product?): String {
        val columns = listOf(
            receipt.id.toString(),
            receipt.purchaseDate,
            plainText(receipt.storeName),
            plainText(receipt.currency),
            item?.category.orEmpty(),
            plainText(item?.name.orEmpty()),
            plainText(item?.rawText.orEmpty()),
            item?.quantity?.toString().orEmpty(),
            plainText(item?.unit.orEmpty()),
            item?.unitPriceCents?.let { MoneyUtils.centsToPlainString(it) }.orEmpty(),
            item?.totalPriceCents?.let { MoneyUtils.centsToPlainString(it) }.orEmpty(),
            MoneyUtils.centsToPlainString(receipt.taxCents),
            MoneyUtils.centsToPlainString(receipt.discountsCents),
            MoneyUtils.centsToPlainString(receipt.totalCents),
            plainText(store),
            plainText(product?.name.orEmpty()),
            product?.kind?.displayName.orEmpty(),
            product?.size?.label.orEmpty()
        )
        return columns.joinToString(",") { escapeCsv(it) }
    }

    /**
     * Text printed on a receipt is not trusted: a cell starting with one of these characters would run
     * as a formula in Excel or Sheets. The apostrophe is the usual way to mark a cell as text.
     */
    internal fun plainText(value: String): String =
        if (value.trimStart().firstOrNull() in FORMULA_STARTERS) "'$value" else value

    internal fun escapeCsv(value: String): String {
        val needsQuoting = value.contains(',') ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        if (!needsQuoting) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}
