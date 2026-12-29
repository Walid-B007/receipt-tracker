package com.receipttracker.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.ui.theme.appColors

@Composable
fun GroceryCategory.tint(): Color {
    val (light, dark) = when (this) {
        GroceryCategory.PRODUCE -> 0xFF2E7D32 to 0xFF8FD694
        GroceryCategory.MEAT_SEAFOOD -> 0xFFB3382C to 0xFFF2A79F
        GroceryCategory.DAIRY_EGGS -> 0xFF2B62B8 to 0xFFA5C5F5
        GroceryCategory.BAKERY -> 0xFFA65E00 to 0xFFF0BE7C
        GroceryCategory.PANTRY_STAPLES -> 0xFF7A5230 to 0xFFD9B894
        GroceryCategory.FROZEN -> 0xFF0B7285 to 0xFF86D2E0
        GroceryCategory.BEVERAGES -> 0xFF6A45B8 to 0xFFC9B3F5
        GroceryCategory.SNACKS_SWEETS -> 0xFFB0326F to 0xFFF3A6C8
        GroceryCategory.HOUSEHOLD -> 0xFF4B5F73 to 0xFFB3C4D4
        GroceryCategory.PERSONAL_CARE -> 0xFF00796B to 0xFF80D0C4
        GroceryCategory.ALCOHOL -> 0xFF8C2F4B to 0xFFE6A3B7
        GroceryCategory.HOME_LEISURE -> 0xFF66661A to 0xFFD2D28A
        GroceryCategory.OTHER -> 0xFF5F6B68 to 0xFFB9C4C1
    }
    return Color(if (MaterialTheme.appColors.isDark) dark else light)
}

/**
 * Colours of the spending chart, in the order its slices are drawn: neighbours in this order stay apart
 * for colour-blind readers too. Everything that is not food shares one grey, as more hues would not be told apart.
 */
private val chartColors = listOf(
    GroceryCategory.DAIRY_EGGS to (0xFF257DE0 to 0xFF338CED),
    GroceryCategory.BAKERY to (0xFFF47230 to 0xFFE76624),
    GroceryCategory.FROZEN to (0xFF00B894 to 0xFF00A888),
    GroceryCategory.PANTRY_STAPLES to (0xFFF2A600 to 0xFFD28E05),
    GroceryCategory.SNACKS_SWEETS to (0xFFEE7FAC to 0xFFE24D8B),
    GroceryCategory.PRODUCE to (0xFF008A17 to 0xFF0AAC23),
    GroceryCategory.BEVERAGES to (0xFF6A4CE2 to 0xFF9887EF),
    GroceryCategory.MEAT_SEAFOOD to (0xFFEC4647 to 0xFFEB6263)
)

val chartOrder: List<GroceryCategory> = chartColors.map { it.first }.let { food -> food + (GroceryCategory.entries - food.toSet()) }

@Composable
fun GroceryCategory.chartColor(): Color {
    val (light, dark) = chartColors.firstOrNull { it.first == this }?.second ?: (0xFF8A9693 to 0xFF84918E)
    return Color(if (MaterialTheme.appColors.isDark) dark else light)
}
