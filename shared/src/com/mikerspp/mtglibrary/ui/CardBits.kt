package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mikerspp.mtglibrary.data.CardEntity

@Composable
fun CardThumb(url: String?, width: Dp = 40.dp) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .width(width)
            .aspectRatio(CARD_RATIO)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardRow(
    card: CardEntity,
    quantity: Int,
    foil: Int = 0,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    pending: Int = 0,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface)
            .background(colorBrush(card.colors, 0.22f))
            .then(if (pending > 0) Modifier.background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f)) else Modifier)
            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(contentAlignment = Alignment.Center) {
                CardThumb(card.imageSmall)
                if (selected) {
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        },
        headlineContent = { Text(card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                "${card.setCode.uppercase()} #${card.collectorNumber} · ${card.typeLine}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (pending > 0) {
                        Text("⇄$pending ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                    }
                    if (foil > 0) {
                        Text("✦$foil ", style = MaterialTheme.typography.labelLarge, color = FOIL_GOLD)
                    }
                    Text("×$quantity", style = MaterialTheme.typography.titleMedium)
                }
                Text(euro(card.priceEur), style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}
