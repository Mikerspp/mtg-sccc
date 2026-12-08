package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mikerspp.mtglibrary.data.CardEntity

object PickerView {
    var gallery by mutableStateOf(false)
    var onChange: (Boolean) -> Unit = {}

    fun toggle() {
        gallery = !gallery
        onChange(gallery)
    }
}

val GALLERY_MIN = 150.dp

@Composable
fun GalleryToggle() {
    IconButton(onClick = { PickerView.toggle() }) {
        if (PickerView.gallery) {
            Icon(Icons.Default.Reorder, "Show as list")
        } else {
            Icon(Icons.Default.GridView, "Show as gallery")
        }
    }
}

fun Modifier.onSecondaryClick(action: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed && !e.buttons.isPrimaryPressed) {
                e.changes.forEach { it.consume() }
                action()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PickTile(
    card: CardEntity,
    picked: Boolean,
    badges: List<String>,
    onTap: () -> Unit,
    onZoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    val hiRes = LocalHiResImages.current
    val url = (if (hiRes) largeImage(card.imageNormal) else card.imageNormal) ?: card.imageSmall
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(CARD_RATIO)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (picked) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .onSecondaryClick(onZoom)
            .combinedClickable(onClick = onTap, onLongClick = onZoom)
    ) {
        if (url == null) {
            Text(card.name, Modifier.align(Alignment.Center).padding(6.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        } else {
            AsyncImage(
                model = url,
                contentDescription = card.name,
                contentScale = ContentScale.Crop,
                filterQuality = if (hiRes) FilterQuality.High else FilterQuality.Low,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (picked) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Check, "Picked", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
        if (badges.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                badges.forEach { b ->
                    Surface(color = Color.Black.copy(alpha = 0.72f), contentColor = Color.White, shape = RoundedCornerShape(10.dp)) {
                        Text(b, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ZoomDialog(card: CardEntity, onDismiss: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = extra,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlipCardImage(card, hiRes = true, modifier = Modifier.fillMaxWidth())
                if (card.oracleText.isNotBlank()) {
                    Text(card.oracleText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    )
}
