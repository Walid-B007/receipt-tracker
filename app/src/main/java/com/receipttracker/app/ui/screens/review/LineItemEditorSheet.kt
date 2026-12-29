package com.receipttracker.app.ui.screens.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.ui.components.AppChip
import com.receipttracker.app.ui.components.ChipPicture
import com.receipttracker.app.ui.components.SupportingText

/** Adds an item when [existing] is null, otherwise edits it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LineItemEditorSheet(
    existing: EditableLineItem?,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (EditableLineItem) -> Unit,
    onDelete: () -> Unit
) {
    val initial = existing ?: EditableLineItem()
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var quantity by rememberSaveable { mutableStateOf(initial.quantityText) }
    var unit by rememberSaveable { mutableStateOf(initial.unit) }
    var price by rememberSaveable { mutableStateOf(initial.totalPriceText) }
    var category by rememberSaveable { mutableStateOf(initial.category) }

    val quantityIsValid = quantity.isBlank() || (MoneyUtils.parseDecimal(quantity)?.signum() ?: 0) > 0
    val canSave = (name.isNotBlank() || initial.rawText.isNotBlank()) &&
        quantityIsValid && price.isNotBlank() && MoneyUtils.isAcceptableAmount(price)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (existing == null) "Add item" else "Edit item", style = MaterialTheme.typography.titleLarge)
            if (initial.rawText.isNotBlank() && initial.rawText != initial.name) {
                SupportingText("Printed as \"${initial.rawText}\"")
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Item name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(
                    label = "Price paid",
                    value = price,
                    // Refunds and bottle deposits are printed as negative lines.
                    onValueChange = { price = MoneyUtils.sanitizeAmountInput(it, allowNegative = true) },
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = MoneyUtils.sanitizeAmountInput(it) },
                    label = { Text("Qty") },
                    singleLine = true,
                    isError = !quantityIsValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(0.8f)
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("Unit") },
                    placeholder = { Text("kg") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.weight(0.8f)
                )
            }
            val preview = initial.copy(quantityText = quantity.ifBlank { "1" }, totalPriceText = price)
            preview.unitPriceCents()?.takeIf { it > 0L && preview.quantityText != "1" }?.let { cents ->
                SupportingText("${MoneyUtils.formatCents(cents, currency)} per ${unit.ifBlank { "piece" }}")
            }
            Text("Category", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GroceryCategory.entries.forEach { option ->
                    AppChip(
                        selected = category == option,
                        onClick = { category = option },
                        label = option.displayName,
                        leadingIcon = { ChipPicture(option) }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (existing != null) {
                    TextButton(onClick = onDelete) {
                        Text("Remove item", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = canSave,
                    onClick = {
                        onSave(
                            initial.copy(
                                name = name.trim(),
                                quantityText = quantity.trim().ifBlank { "1" },
                                unit = unit.trim(),
                                totalPriceText = price.trim(),
                                category = category
                            )
                        )
                    }
                ) { Text(if (existing == null) "Add" else "Done") }
            }
        }
    }
}
