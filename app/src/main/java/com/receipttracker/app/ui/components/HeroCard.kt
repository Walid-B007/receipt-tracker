package com.receipttracker.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.receipttracker.app.ui.theme.HeroColors
import com.receipttracker.app.ui.theme.appColors

private val HeroShape = RoundedCornerShape(28.dp)

/** The one highlighted card of a screen, for its most important figure. Everything in it gets light colours. */
@Composable
fun HeroCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(22.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val appColors = MaterialTheme.appColors
    Box(
        modifier
            .fillMaxWidth()
            .shadow(10.dp, HeroShape, ambientColor = appColors.shadow, spotColor = appColors.shadow)
            .clip(HeroShape)
            .background(Brush.linearGradient(appColors.hero))
            .drawBehind {
                // Two large soft discs, partly outside the card.
                drawCircle(Color.White.copy(alpha = 0.05f), radius = size.width * 0.42f, center = Offset(size.width * 0.96f, size.height * 0.1f))
                drawCircle(Color.White.copy(alpha = 0.05f), radius = size.width * 0.26f, center = Offset(size.width * 0.8f, size.height * 1.05f))
            }
    ) {
        MaterialTheme(colorScheme = HeroColors, typography = MaterialTheme.typography) {
            CompositionLocalProvider(LocalContentColor provides HeroColors.onSurface) {
                Column(Modifier.padding(contentPadding), content = content)
            }
        }
    }
}

/** Switches between a few views of one screen. */
@Composable
fun SegmentedSwitch(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.appColors.card, CircleShape)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val container by animateColorAsState(if (isSelected) scheme.primary else scheme.primary.copy(alpha = 0f), label = "segment")
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(container)
                    .selectable(isSelected, role = Role.Tab) { onSelect(index) }
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** One of the illustrations. Decorative: the words next to it say the same. */
@Composable
fun Scene(@DrawableRes picture: Int, modifier: Modifier = Modifier, size: Dp = 210.dp) =
    AsyncImage(picture, contentDescription = null, modifier = modifier.size(size))

/** Fills a screen that has nothing to show yet, and says what to do about it. */
@Composable
fun EmptyState(
    @DrawableRes picture: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Scene(picture)
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        actions()
    }
}
