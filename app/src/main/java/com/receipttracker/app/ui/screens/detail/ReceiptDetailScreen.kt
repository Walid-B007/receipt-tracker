package com.receipttracker.app.ui.screens.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ReceiptDates
import com.receipttracker.app.data.model.ReceiptReconciler
import com.receipttracker.app.ui.components.AppScaffold
import com.receipttracker.app.ui.components.CategoryPicture
import com.receipttracker.app.ui.components.ItemPicture
import com.receipttracker.app.ui.components.ReceiptImageStrip
import com.receipttracker.app.ui.components.StoreBadge
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.components.TornPaperShape
import com.receipttracker.app.ui.components.ZoomableImageDialog
import com.receipttracker.app.ui.screens.review.formatQuantity
import com.receipttracker.app.ui.theme.appColors
import com.receipttracker.app.ui.theme.tabular

@Composable
fun ReceiptDetailScreen(
    viewModel: ReceiptDetailViewModel,
    onBack: () -> Unit,
    onEditClick: (Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    var zoomedImagePath by rememberSaveable { mutableStateOf<String?>(null) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(deleted) {
        if (deleted) onBack()
    }

    AppScaffold(
        title = "Receipt",
        onBack = onBack,
        actions = {
            (state as? ReceiptDetailUiState.Loaded)?.let { loaded ->
                IconButton(onClick = { onEditClick(loaded.entry.receipt.id) }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit receipt")
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete receipt")
                }
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        when (val current = state) {
            is ReceiptDetailUiState.Loaded -> Column(
                modifier = contentModifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ReceiptPaper(current, Modifier.padding(horizontal = 16.dp))
                ReceiptImageStrip(
                    imagePaths = remember(current.entry.receipt.imagePathsJson) { current.entry.receipt.imagePaths() },
                    onImageClick = { zoomedImagePath = it }
                )
            }
            ReceiptDetailUiState.Loading -> Box(contentModifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            ReceiptDetailUiState.NotFound -> Box(contentModifier, contentAlignment = Alignment.Center) {
                if (!deleted) SupportingText("This receipt no longer exists.")
            }
        }
    }

    zoomedImagePath?.let { path ->
        ZoomableImageDialog(imagePath = path, onDismiss = { zoomedImagePath = null })
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete this receipt?") },
            text = { Text("The receipt, its items and its scanned images are removed from this device. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteReceipt()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ReceiptPaper(loaded: ReceiptDetailUiState.Loaded, modifier: Modifier = Modifier) {
    val entry = loaded.entry
    val receipt = entry.receipt
    fun money(cents: Long) = MoneyUtils.formatCents(cents, receipt.currency)
    val report = remember(entry) {
        ReceiptReconciler.reconcile(
            itemsTotalCents = entry.items.map { it.totalPriceCents },
            discountsCents = receipt.discountsCents,
            taxCents = receipt.taxCents,
            receiptTotalCents = receipt.totalCents,
            purchaseDate = receipt.purchaseDate,
            currencyCode = receipt.currency
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = remember { TornPaperShape() },
        color = MaterialTheme.appColors.card
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 30.dp)) {
            StoreBadge(loaded.storeName.ifBlank { "Untitled Store" }, Modifier.align(Alignment.CenterHorizontally), size = 128.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                text = receipt.storeName.ifBlank { "Untitled Store" },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            receipt.storeAddress?.takeIf { it.isNotBlank() }?.let { CenteredDetail(it) }
            CenteredDetail(ReceiptDates.formatForDisplay(receipt.purchaseDate))

            PerforatedLine()

            if (entry.items.isEmpty()) {
                SupportingText("No items recorded. Edit the receipt to add them.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    entry.items.forEach { ItemLine(it, loaded.products[it.id], money(it.totalPriceCents)) }
                }
            }

            PerforatedLine()

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (entry.items.isNotEmpty()) SummaryLine("Items", money(report.itemsSumCents))
                if (receipt.discountsCents > 0L) SummaryLine("Discounts", "-${money(receipt.discountsCents)}")
                if (receipt.taxCents > 0L) {
                    SummaryLine(if (report.isTaxIncluded) "Tax (included)" else "Tax", money(receipt.taxCents))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Total", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(money(receipt.totalCents), style = MaterialTheme.typography.headlineMedium.tabular)
            }
            if (entry.items.isNotEmpty() && !report.isBalanced) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = report.warnings.first(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.appColors.warning
                )
            }
            receipt.notes?.takeIf { it.isNotBlank() }?.let { note ->
                PerforatedLine()
                SupportingText(note)
            }
        }
    }
}

@Composable
private fun CenteredDetail(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
    )
}

@Composable
private fun ItemLine(item: LineItemEntity, product: Product?, price: String) {
    val category = GroceryCategory.fromWireName(item.category)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (product != null) ItemPicture(product) else CategoryPicture(category)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            val unit = item.unit?.takeIf { it.isNotBlank() }
            val quantity = if (item.quantity == 1.0 && unit == null) null else {
                listOfNotNull(formatQuantity(item.quantity), unit ?: "pcs").joinToString(" ")
            }
            SupportingText(listOfNotNull(category.displayName, quantity).joinToString(" · "))
        }
        Spacer(Modifier.width(12.dp))
        Text(price, style = MaterialTheme.typography.bodyLarge.tabular)
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium.tabular)
    }
}

@Composable
private fun PerforatedLine() {
    val color = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp)
            .height(2.dp)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        )
    }
}
