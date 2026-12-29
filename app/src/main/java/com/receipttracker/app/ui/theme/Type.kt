package com.receipttracker.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.receipttracker.app.R

/** Figtree (SIL Open Font License, see assets/licenses). One variable file holds every weight. */
@OptIn(ExperimentalTextApi::class)
private val Figtree = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(R.font.figtree, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    }
)

private fun style(size: Int, lineHeight: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = Figtree,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp
)

val ReceiptTypography = Typography(
    displaySmall = style(40, 46, FontWeight.Bold, -1.0),
    headlineMedium = style(30, 36, FontWeight.Bold, -0.6),
    headlineSmall = style(24, 30, FontWeight.Bold, -0.4),
    titleLarge = style(20, 26, FontWeight.Bold, -0.2),
    titleMedium = style(17, 23, FontWeight.SemiBold, -0.1),
    titleSmall = style(15, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 23, FontWeight.Medium),
    bodyMedium = style(15, 21, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(15, 20, FontWeight.SemiBold),
    labelMedium = style(13, 17, FontWeight.SemiBold),
    labelSmall = style(12, 16, FontWeight.SemiBold)
)

/** Equal-width digits, so amounts stacked in a column line up like on a printed receipt. */
val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")
