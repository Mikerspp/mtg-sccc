package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.DeckFormat
import com.mikerspp.mtglibrary.data.DeckImportService
import com.mikerspp.mtglibrary.data.FORMAT_COMMANDER
import com.mikerspp.mtglibrary.data.FORMAT_NORMAL
import com.mikerspp.mtglibrary.data.ImportPlan
import com.mikerspp.mtglibrary.data.PreconInfo
import com.mikerspp.mtglibrary.data.boardLabel
import com.mikerspp.mtglibrary.data.parseDecklist
import kotlinx.coroutines.launch

private enum class PreconFilter(val label: String) { ALL("All"), COMMANDER("Commander"), OTHER("Other") }

@Composable
fun ImportDeckPanel(
    service: DeckImportService,
    save: suspend (ImportPlan, Boolean) -> String,
    onDone: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(0) }
    var plan by remember { mutableStateOf<ImportPlan?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun run(label: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        error = null
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                error = "Failed: ${e.message ?: "network error"}"
            }
            busy = null
        }
    }

    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        busy?.let {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val current = plan
        if (current == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Precons") })
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Paste a list") })
            }
            if (tab == 0) {
                PreconPicker(service, Modifier.weight(1f)) { p ->
                    run("Loading ${p.name}…") {
                        val parsed = service.preconLines(p)
                        plan = service.resolve(parsed, p.name, if (p.isCommander) FORMAT_COMMANDER else FORMAT_NORMAL)
                    }
                }
            } else {
                PasteList(Modifier.weight(1f), enabled = busy == null) { name, text ->
                    run("Looking up cards…") {
                        val parsed = parseDecklist(text)
                        if (parsed.lines.isEmpty()) {
                            error = "No cards found in the text."
                        } else {
                            plan = service.resolve(parsed, name.ifBlank { parsed.name ?: "Imported deck" }, null)
                        }
                    }
                }
            }
        } else {
            Review(
                plan = current,
                enabled = busy == null,
                onChange = { plan = it },
                onBack = { plan = null },
                modifier = Modifier.weight(1f),
            ) { own ->
                run("Importing…") { onDone(save(current, own)) }
            }
        }
    }
}

@Composable
private fun PreconPicker(service: DeckImportService, modifier: Modifier, onPick: (PreconInfo) -> Unit) {
    var all by remember { mutableStateOf<List<PreconInfo>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PreconFilter.COMMANDER) }
    LaunchedEffect(Unit) {
        try {
            all = service.precons()
        } catch (e: Exception) {
            failed = "Could not load the precon list. Check the internet connection."
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search precons or set code") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreconFilter.entries.forEach { f ->
                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
            }
        }
        val list = all
        when {
            failed != null -> Text(failed ?: "")
            list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> {
                val q = query.trim()
                val shown = list.filter { p ->
                    (q.isEmpty() || p.name.contains(q, true) || p.code.equals(q, true)) &&
                        when (filter) {
                            PreconFilter.ALL -> true
                            PreconFilter.COMMANDER -> p.isCommander
                            PreconFilter.OTHER -> !p.isCommander
                        }
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (shown.isEmpty()) item { Text("No precons match.", Modifier.padding(16.dp)) }
                    items(shown, key = { it.fileName }) { p ->
                        ListItem(
                            modifier = Modifier.clickable { onPick(p) },
                            headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text("${p.type} · ${p.code} · ${p.releaseDate.take(4)}") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PasteList(modifier: Modifier, enabled: Boolean, onReview: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            placeholder = { Text("Deck name") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("1 Sol Ring\n1 Arcane Signet\n...\n\nWorks with Moxfield, Archidekt and Arena exports.") },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        Button(
            onClick = { onReview(name, text) },
            enabled = enabled && text.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Review") }
    }
}

@Composable
private fun Review(
    plan: ImportPlan,
    enabled: Boolean,
    onChange: (ImportPlan) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
    onImport: (Boolean) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = plan.name,
            onValueChange = { onChange(plan.copy(name = it)) },
            singleLine = true,
            label = { Text("Deck name") },
            modifier = Modifier.fillMaxWidth(),
        )
        FormatPicker(DeckFormat.of(plan.format), { onChange(plan.copy(format = it.id)) }, Modifier.fillMaxWidth())
        val commanderNames = plan.lines.filter { it.commander }.map { it.card.name }.distinct()
        if (plan.commanderDeck && commanderNames.isNotEmpty()) {
            Text("Commander: ${commanderNames.take(2).joinToString(" + ")}", style = MaterialTheme.typography.titleSmall)
        }
        Text("${plan.total} cards found", style = MaterialTheme.typography.titleSmall)
        if (plan.missing.isNotEmpty()) {
            Text(
                "Not found (${plan.missing.size}): ${plan.missing.take(8).joinToString(", ")}${if (plan.missing.size > 8) "…" else ""}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            items(plan.lines) { l ->
                ListItem(
                    leadingContent = { CardThumb(l.card.imageSmall, 32.dp) },
                    headlineContent = { Text("${l.quantity}× ${l.card.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            "${l.card.setCode.uppercase()} #${l.card.collectorNumber}" +
                                (if (l.foil) " · ✦ foil" else "") + (if (l.commander) " · commander" else "") +
                                (if (l.board != BOARD_MAIN) " · ${boardLabel(l.board).lowercase()}" else ""),
                        )
                    },
                )
            }
        }
        Button(onClick = { onImport(true) }, enabled = enabled && plan.lines.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text("Import – I own it (add to library)")
        }
        OutlinedButton(onClick = { onImport(false) }, enabled = enabled && plan.lines.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text("Import as deck only")
        }
        TextButton(onClick = onBack, enabled = enabled) { Text("Back") }
    }
}
