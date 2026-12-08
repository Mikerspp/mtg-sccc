package com.mikerspp.mtglibrary.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mikerspp.mtglibrary.data.CardEntity

@Composable
fun FlipCardImage(card: CardEntity, hiRes: Boolean, modifier: Modifier = Modifier) {
    var back by remember(card.id) { mutableStateOf(false) }
    val angle by animateFloatAsState(if (back) 180f else 0f, tween(450), label = "flip")
    val back2 = card.backImage?.takeIf { it.isNotEmpty() }
    val showBack = back2 != null && angle > 90f
    val url = if (showBack) back2 else card.imageNormal
    Box(modifier.aspectRatio(CARD_RATIO)) {
        AsyncImage(
            model = if (hiRes) largeImage(url) else url,
            contentDescription = card.name,
            filterQuality = if (hiRes) FilterQuality.High else FilterQuality.Low,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationY = if (showBack) angle - 180f else angle
                    cameraDistance = 12f * density
                }
                .clip(RoundedCornerShape(12.dp))
                .then(if (back2 != null) Modifier.clickable { back = !back } else Modifier),
        )
        if (back2 != null) {
            FilledTonalIconButton(
                onClick = { back = !back },
                modifier = Modifier
                    .align(BiasAlignment(1f, -0.55f))
                    .padding(8.dp),
            ) { Icon(Icons.Default.Autorenew, if (back) "Show front" else "Show back") }
        }
    }
}
