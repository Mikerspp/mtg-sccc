package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import com.mikerspp.mtglibrary.desktop.scan.Guide
import com.mikerspp.mtglibrary.desktop.scan.Scanner
import com.mikerspp.mtglibrary.ui.CardThumb
import java.awt.Rectangle

@Composable
fun ScanPage(repo: DesktopRepository, scanner: Scanner) {
    LaunchedEffect(Unit) { if (scanner.cameras.isEmpty()) scanner.loadCameras() }
    DisposableEffect(Unit) { onDispose { scanner.stop() } }
    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Color.Black, MaterialTheme.shapes.medium),
            contentAlignment = Alignment.Center,
        ) {
            val frame = scanner.preview
            if (frame == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Videocam, null, tint = Color.Gray)
                    Text(if (scanner.running) "Starting camera…" else "Camera off", color = Color.Gray)
                }
            } else {
                Box(Modifier.aspectRatio(frame.width.toFloat() / frame.height)) {
                    Image(frame, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    GuideOverlay(frame.width, frame.height)
                }
            }
        }
        Column(
            Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Scan cards", style = MaterialTheme.typography.headlineSmall)
            CameraPicker(scanner)
            TargetPicker(repo, scanner)
            Setting("Add without asking", scanner.auto) { scanner.auto = it }
            Setting("Foil", scanner.foil) { scanner.foil = it }
            HorizontalDivider()
            Text(scanner.status, style = MaterialTheme.typography.bodyMedium)
            Text("Added this session: ${scanner.count}", style = MaterialTheme.typography.bodySmall)
            ScanResult(scanner)
            HorizontalDivider()
            Text(
                "Tips: fill the frame with the card. Keep the name in the top band and the set code in the bottom band. " +
                    "Use even light and avoid glare. Hold still for a moment.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GuideOverlay(w: Int, h: Int) {
    Canvas(Modifier.fillMaxSize()) {
        val s = size.width / w
        fun box(r: Rectangle, color: Color) = drawRect(
            color,
            Offset(r.x * s, r.y * s),
            Size(r.width * s, r.height * s),
            style = Stroke(2.dp.toPx()),
        )
        val card = Guide.card(w, h)
        box(card, Color.White.copy(alpha = 0.8f))
        box(Guide.name(card), Color(0xFF4FC3F7))
        box(Guide.collector(card), Color(0xFFFFB74D))
    }
}

@Composable
private fun CameraPicker(scanner: Scanner) {
    var open by remember { mutableStateOf(false) }
    val name = scanner.cameras.getOrNull(scanner.camera) ?: "No camera"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            OutlinedButton(onClick = { open = true }, enabled = !scanner.running && scanner.cameras.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text(name, Modifier.weight(1f), maxLines = 1)
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(open, onDismissRequest = { open = false }) {
                scanner.cameras.forEachIndexed { i, c ->
                    DropdownMenuItem(text = { Text(c) }, onClick = {
                        scanner.camera = i
                        open = false
                    })
                }
            }
        }
        if (scanner.running) {
            Button(onClick = { scanner.stop() }) { Text("Stop") }
        } else if (scanner.cameras.isEmpty()) {
            TextButton(onClick = { scanner.loadCameras() }) { Text("Refresh") }
        } else {
            Button(onClick = { scanner.start() }) { Text("Start") }
        }
    }
}

@Composable
private fun TargetPicker(repo: DesktopRepository, scanner: Scanner) {
    val decks by repo.decks.collectAsState()
    var open by remember { mutableStateOf(false) }
    val label = scanner.target?.let { uid -> decks.find { it.uid == uid }?.name } ?: "Library"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Add to", style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(label, Modifier.weight(1f), maxLines = 1)
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("Library") }, onClick = {
                    scanner.target = null
                    open = false
                })
                decks.forEach { d ->
                    DropdownMenuItem(text = { Text(d.name) }, onClick = {
                        scanner.target = d.uid
                        open = false
                    })
                }
            }
        }
        if (scanner.target != null) {
            Text(
                "A library copy is added too if you own none.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Setting(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Composable
private fun ScanResult(scanner: Scanner) {
    val pending = scanner.pending
    val card = pending?.first ?: scanner.last ?: return
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardThumb(card.imageNormal ?: card.imageSmall, 96.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(card.name, style = MaterialTheme.typography.titleSmall)
                Text("${card.setCode.uppercase()} #${card.collectorNumber}", style = MaterialTheme.typography.bodySmall)
                if (pending != null && !pending.second) {
                    Text(
                        "Set not read. Printing may differ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pending != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { scanner.confirm() }) { Text("Add") }
                        TextButton(onClick = { scanner.skip() }) { Text("Skip") }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { scanner.again() }) { Text("+1") }
                        TextButton(onClick = { scanner.undo() }, enabled = scanner.canUndo) { Text("Undo") }
                    }
                }
            }
        }
    }
}
