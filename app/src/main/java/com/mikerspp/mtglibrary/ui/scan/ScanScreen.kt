@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mikerspp.mtglibrary.ui.AddByNameDialog
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.appViewModel
import com.mikerspp.mtglibrary.ui.euro

@Composable
fun ScanScreen(onCard: (String) -> Unit) {
    val vm = appViewModel { ScanViewModel(it) }
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    var torch by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    LaunchedEffect(Unit) {
        vm.events.collect {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (vm.sound) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        }
    }

    val analyzer = remember { NameAnalyzer { vm.onFrame(it) } }
    DisposableEffect(Unit) { onDispose { analyzer.close() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan") },
                actions = {
                    IconButton(onClick = { addDialog = true }) { Icon(Icons.Default.Keyboard, "Type a name") }
                    IconButton(onClick = { vm.sound = !vm.sound }) {
                        Icon(if (vm.sound) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff, "Sound")
                    }
                    IconButton(onClick = { torch = !torch }) {
                        Icon(if (torch) Icons.Default.FlashOn else Icons.Default.FlashOff, "Light")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Bulk mode", Modifier.padding(end = 8.dp))
                Switch(checked = vm.bulk, onCheckedChange = { vm.setBulkMode(it) })
                Spacer(Modifier.weight(1f))
                Text("${vm.sessionCount} added", style = MaterialTheme.typography.titleMedium)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.aspectRatio(3f / 4f, matchHeightConstraintsFirst = true)) {
                    if (granted) {
                        CameraPreview(analyzer, torch, Modifier.fillMaxSize())
                        GuideOverlay(Modifier.fillMaxSize())
                    } else {
                        Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("Camera permission needed.")
                            Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                        }
                    }
                }
            }
            Text(
                vm.status,
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ResultPanel(vm, onCard)
        }
    }

    if (addDialog) AddByNameDialog(onDismiss = { addDialog = false }, onAdded = { vm.addedManually(it) })
}

@Composable
private fun ResultPanel(vm: ScanViewModel, onCard: (String) -> Unit) {
    val pending = vm.pending
    val last = vm.last
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .padding(12.dp)
                .heightIn(min = 72.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                pending != null -> {
                    CardThumb(pending.imageSmall, 48.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(pending.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${pending.setCode.uppercase()} · ${euro(pending.priceEur)}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { vm.skip() }) { Text("Skip") }
                    Button(onClick = { vm.confirm() }) { Text("Add") }
                }
                last != null -> {
                    Row(
                        Modifier
                            .weight(1f)
                            .clickable { onCard(last.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardThumb(last.imageSmall, 48.dp)
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            Text(last.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("×${vm.lastQuantity} · ${euro(last.priceEur)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    IconButton(onClick = { vm.undo() }, enabled = vm.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, "Undo")
                    }
                    FilledTonalButton(onClick = { vm.plusOne() }) { Text("+1") }
                }
                else -> Text(
                    "Fit the card in the frame. Keep the name inside the yellow strip.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
