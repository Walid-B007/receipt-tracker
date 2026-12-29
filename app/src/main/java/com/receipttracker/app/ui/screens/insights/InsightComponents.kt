package com.receipttracker.app.ui.screens.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.receipttracker.app.data.model.MoneyUtils
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ProductSpend
import com.receipttracker.app.ui.components.ItemPicture
import com.receipttracker.app.ui.components.SupportingText
import com.receipttracker.app.ui.screens.review.formatQuantity
import com.receipttracker.app.ui.theme.tabular
import kotlin.math.roundToInt

@Composable
internal fun SmallStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        SupportingText(label)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

/** A short state in words, on a light shade of its colour. */
@Composable
internal fun StateLabel(text: String, container: Color, content: Color, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.labelMedium,
    color = content,
    modifier = modifier.background(container, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)
)

@Composable
internal fun LabelledAmount(label: String, cents: Long, currency: String) {
    Row {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(MoneyUtils.formatCents(cents, currency), style = MaterialTheme.typography.bodyLarge.tabular)
    }
}

@Composable
internal fun ClickableRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Name, amount and share are always written out, so the bar's [color] is never the only clue. */
@Composable
internal fun SpendBarRow(
    label: String,
    cents: Long,
    largestCents: Long,
    totalCents: Long,
    currency: String,
    color: Color,
    onClick: () -> Unit,
    picture: (@Composable () -> Unit)? = null
) {
    ClickableRow(onClick) {
        if (picture != null) {
            picture()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            LabelledAmount(label, cents, currency)
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)) {
                    Box(
                        Modifier
                            .fillMaxWidth((cents.toFloat() / largestCents.coerceAtLeast(1L)).coerceIn(0.01f, 1f))
                            .height(8.dp)
                            .background(color, CircleShape)
                    )
                }
                // The same width in every row, or bars of the same length would mean different amounts.
                Text(
                    "${(cents * 100.0 / totalCents.coerceAtLeast(1L)).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall.tabular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(with(LocalDensity.current) { 44.sp.toDp() })
                )
            }
        }
    }
}

/** One line about a product or category: a picture, two lines of text and a figure. */
@Composable
internal fun ProductLine(
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit,
    valueColor: Color = Color.Unspecified,
    valueIcon: ImageVector? = null,
    picture: (@Composable () -> Unit)? = null
) {
    ClickableRow(onClick) {
        if (picture != null) {
            picture()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            SupportingText(subtitle)
        }
        Spacer(Modifier.width(12.dp))
        if (valueIcon != null) {
            Icon(valueIcon, contentDescription = null, tint = valueColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(value, style = MaterialTheme.typography.bodyLarge.tabular, color = valueColor)
    }
}

@Composable
internal fun ProductSpendLine(entry: ProductSpend, currency: String, onClick: (String) -> Unit) = ProductLine(
    picture = { ItemPicture(entry.product) },
    title = productTitle(entry.product),
    subtitle = "${boughtText(entry.pieces)} · ${entry.product.storeNames.joinToString()}",
    value = MoneyUtils.formatCents(entry.totalCents, currency),
    onClick = { onClick(entry.product.key) }
)

internal fun productTitle(product: Product): String =
    listOfNotNull(product.name, product.size?.label).joinToString(", ")

internal fun boughtText(pieces: Double): String = "${formatQuantity(pieces)} bought"
