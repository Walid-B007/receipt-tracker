package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.PackSize
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.ui.components.AppChip
import com.receipttracker.app.ui.components.ChipPicture
import com.receipttracker.app.ui.components.ItemPicture
import com.receipttracker.app.ui.components.SupportingText

/** Corrects how a product is labelled, everywhere and for future receipts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProductLabelSheet(
    product: Product,
    others: List<Product>,
    onDismiss: () -> Unit,
    onSave: (name: String, category: GroceryCategory, kind: ProductKind?, size: PackSize?) -> Unit,
    onLink: (Product) -> Unit,
    onReset: () -> Unit
) {
    var isLinking by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        if (isLinking) ProductPicker(others, onPick = onLink)
        else LabelForm(product, onSave, onStartLinking = { isLinking = true }, onReset = onReset)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelForm(
    product: Product,
    onSave: (String, GroceryCategory, ProductKind?, PackSize?) -> Unit,
    onStartLinking: () -> Unit,
    onReset: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(product.name) }
    var category by rememberSaveable { mutableStateOf(product.category) }
    var kind by rememberSaveable { mutableStateOf(product.kind) }
    var sizeText by rememberSaveable { mutableStateOf(product.size?.label.orEmpty()) }
    val size = PackSize.parse(sizeText)
    val isSizeValid = sizeText.isBlank() || size != null

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Edit label", style = MaterialTheme.typography.titleLarge)
        SupportingText("Applies to every receipt with this item, also new ones. The receipts themselves stay as scanned.")
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Item name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        if (product.purchases.any { it.weight == null }) {
            OutlinedTextField(
                value = sizeText,
                onValueChange = { sizeText = it },
                label = { Text("Pack size") },
                supportingText = {
                    Text(
                        if (isSizeValid) "Such as 500 g, 2 L or 12 pack. Used for the price per kg, litre or piece."
                        else "Write a number and a unit: 500 g, 2 L or 12 pack."
                    )
                },
                isError = !isSizeValid,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text("Category", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GroceryCategory.entries.forEach { option ->
                AppChip(
                    selected = category == option,
                    onClick = {
                        category = option
                        if (kind?.category != option) kind = null
                    },
                    label = option.displayName,
                    leadingIcon = { ChipPicture(option) }
                )
            }
        }
        val kinds = ProductKind.of(category)
        if (kinds.isNotEmpty()) {
            Text("Type", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEach { option ->
                    AppChip(
                        selected = kind == option,
                        onClick = { kind = if (kind == option) null else option },
                        label = option.displayName
                    )
                }
            }
        }
        OutlinedButton(onClick = onStartLinking) { Text("Same as another item…") }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (product.hasCorrections || product.isLinked) {
                TextButton(onClick = onReset) { Text(if (product.isLinked) "Separate and reset" else "Reset") }
            }
            Spacer(Modifier.weight(1f))
            Button(enabled = name.isNotBlank() && isSizeValid, onClick = { onSave(name, category, kind, size) }) { Text("Save") }
        }
    }
}

/** For products that different shops name differently, so their prices can be compared. */
@Composable
private fun ProductPicker(products: List<Product>, onPick: (Product) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = products.filter { it.name.contains(query.trim(), ignoreCase = true) }
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Which item is the same?", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search items") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(Modifier.heightIn(min = 320.dp)) {
            items(shown, key = { it.key }) { product ->
                ProductLine(
                    title = productTitle(product),
                    subtitle = product.storeNames.joinToString(),
                    value = "",
                    onClick = { onPick(product) },
                    picture = { ItemPicture(product) }
                )
            }
        }
    }
}
