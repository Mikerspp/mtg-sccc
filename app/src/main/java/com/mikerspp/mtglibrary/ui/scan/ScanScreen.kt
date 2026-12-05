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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.DeckSummary
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.AddByNameDialog
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.NewDeckDialog
import com.mikerspp.mtglibrary.ui.appViewModel
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.price
import com.mikerspp.mtglibrary.ui.card.PrintsSheet
import com.mikerspp.mtglibrary.ui.euro
import kotlinx.coroutines.launch

@Composable
fun ScanScreen(initialDeckId: Long? = null, onCard: (String) -> Unit, onBack: (() -> Unit)? = null) {
    val vm = appViewModel { ScanViewModel(it, initialDeckId) }
    val context = LocalContext.current
    val repo = context.repo
    val scope = rememberCoroutineScope()
    val decks by remember { repo.deckSummaries() }.collectAsStateWithLifecycle(null)
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    var torch by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    var newDeck by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    LaunchedEffect(Unit) {
        vm.events.collect {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (vm.sound) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        }
    }
    LaunchedEffect(decks) {
        val list = decks ?: return@LaunchedEffect
        val target = vm.deckId
        if (target != null && list.none { it.id == target }) vm.setTarget(null)
    }

    val analyzer = remember { NameAnalyzer { vm.onFrame(it) } }
    DisposableEffect(Unit) { onDispose { analyzer.close() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (vm.sessionCount > 0) "Scan · ${vm.sessionCount}" else "Scan") },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    }
                },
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
                TargetPicker(
                    deckId = vm.deckId,
                    decks = decks.orEmpty(),
                    onPick = { vm.setTarget(it) },
                    onNewDeck = { newDeck = true },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = vm.bulk, onClick = { vm.setBulkMode(!vm.bulk) }, label = { Text("Bulk") })
                Spacer(Modifier.width(6.dp))
                FilterChip(selected = vm.foil, onClick = { vm.foil = !vm.foil }, label = { Text("✦ Foil") })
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

    if (addDialog) {
        AddByNameDialog(onDismiss = { addDialog = false }, addToLibrary = false, onAdded = { vm.manual(it) })
    }
    if (newDeck) {
        NewDeckDialog(onDismiss = { newDeck = false }, suggestCommanders = { repo.commanderSuggestions(it) }) { name, format, commanders ->
            val id = repo.createDeckNamed(name, format, commanders)
            vm.setTarget(id)
            newDeck = false
        }
    }
}

@Composable
private fun TargetPicker(
    deckId: Long?,
    decks: List<DeckSummary>,
    onPick: (Long?) -> Unit,
    onNewDeck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val label = if (deckId == null) "Library" else decks.firstOrNull { it.id == deckId }?.name ?: "Deck"
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(if (deckId == null) Icons.Default.LocalLibrary else Icons.Default.Style, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Library") },
                leadingIcon = { Icon(Icons.Default.LocalLibrary, null) },
                onClick = {
                    onPick(null)
                    open = false
                },
            )
            decks.forEach { d ->
                DropdownMenuItem(
                    text = { Text(d.name) },
                    leadingIcon = { Icon(Icons.Default.Style, null) },
                    onClick = {
                        onPick(d.id)
                        open = false
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("New deck…") },
                leadingIcon = { Icon(Icons.Default.Add, null) },
                onClick = {
                    open = false
                    onNewDeck()
                },
            )
        }
    }
}

@Composable
private fun ResultPanel(vm: ScanViewModel, onCard: (String) -> Unit) {
    val pending = vm.pending
    var showPrints by remember(pending == null) { mutableStateOf(false) }
    val last = vm.last
    val toDeck = vm.deckId != null
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            when {
                pending != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CardThumb(pending.imageSmall, 48.dp)
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                        ) {
                            Text(pending.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${pending.setCode.uppercase()} #${pending.collectorNumber} · ${format(pending.price())}" +
                                    if (vm.pendingExact) "" else " · printing not sure",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { showPrints = true }) { Text("Printing") }
                        TextButton(onClick = { vm.skip() }) { Text("Skip") }
                        Button(onClick = { vm.confirm() }) { Text(if (toDeck) "Add to deck" else "Add") }
                    }
                    if (showPrints) {
                        PrintsSheet(pending, onDismiss = { showPrints = false }, title = "Choose printing", hint = "tap one to pick it") { picked ->
                            vm.pickPrinting(picked)
                            showPrints = false
                        }
                    }
                }
                last != null -> {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onCard(last.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardThumb(last.imageSmall, 40.dp)
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            Text(last.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (vm.lastFoil) "✦ " else "") + "${last.setCode.uppercase()} #${last.collectorNumber} · " +
                                    if (toDeck) "In deck ×${vm.lastInDeck} · Own ${vm.lastOwned}" else "Own ${vm.lastOwned} · ${format(last.price())}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { vm.undo() }, enabled = vm.canUndo) {
                            Icon(Icons.AutoMirrored.Filled.Undo, "Undo")
                        }
                        if (toDeck && vm.lastWasOwned) {
                            TextButton(onClick = { vm.libraryCopy() }) { Text("+ Library copy") }
                        }
                        FilledTonalButton(onClick = { vm.plusOne() }) { Text(if (toDeck) "+1 to deck" else "+1") }
                    }
                }
                else -> Text(
                    if (toDeck) "Scanning into a deck. Owned cards won't be duplicated." else "Fit the card in the frame. Name in the yellow strip, set code in the blue one.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
}
