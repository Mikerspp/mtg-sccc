@file:OptIn(ExperimentalLayoutApi::class)

package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.matchesPrinting
import com.mikerspp.mtglibrary.data.price
import kotlinx.coroutines.launch

val BASIC_LANDS = listOf("Plains", "Island", "Swamp", "Mountain", "Forest", "Wastes")

fun printingLabel(card: CardEntity) = "${card.setCode.uppercase()} #${card.collectorNumber}"

@Composable
fun PrintingList(
    prints: List<CardEntity>,
    owned: Map<String, Int>,
    currentId: String?,
    addMode: Boolean,
    onPick: (CardEntity) -> Unit,
    onAdd: (CardEntity, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = if (addMode) "tap + to add a copy" else "tap one to move copies there",
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(prints, query) { prints.filter { matchesPrinting(it, query) } }
    Column(modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Set, code, number or year") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
        )
        Text(
            "${shown.size} of ${prints.size} printings · $hint",
            Modifier.padding(vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.id }) { p ->
                val own = owned[p.id] ?: 0
                ListItem(
                    modifier = if (addMode) Modifier else Modifier.clickable { onPick(p) },
                    leadingContent = { CardThumb(p.imageSmall, 44.dp) },
                    headlineContent = { Text(p.setName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            "${printingLabel(p)} · ${p.releasedAt.take(4)} · ${format(p.price())}" + if (own > 0) " · own $own" else "",
                            maxLines = 1,
                        )
                    },
                    trailingContent = {
                        if (addMode) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { onAdd(p, true) }) { Text("✦+") }
                                IconButton(onClick = { onAdd(p, false) }) { Icon(Icons.Default.Add, "Add a copy") }
                            }
                        } else if (p.id == currentId) {
                            Icon(Icons.Default.Check, "Current", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun OwnedPrintings(list: List<OwnedCard>, currentId: String, onOpen: (String) -> Unit) {
    if (list.size < 2) return
    Text("Your printings", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    list.forEach { o ->
        val current = o.card.id == currentId
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !current) { onOpen(o.card.id) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardThumb(o.card.imageSmall, 32.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(o.card.setName + if (current) " (this one)" else "", maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${printingLabel(o.card)} · ${format(o.card.price())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                (if (o.foilQuantity > 0) "✦${o.foilQuantity} " else "") + "×${o.quantity + o.foilQuantity}",
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

@Composable
fun MoveCopiesDialog(target: String, normal: Int, foil: Int, onDismiss: () -> Unit, onMove: (Int, Int) -> Unit) {
    var n by remember { mutableStateOf(if (normal > 0) 1 else 0) }
    var f by remember { mutableStateOf(if (normal > 0) 0 else minOf(foil, 1)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to $target") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (normal > 0) CountRow("Normal", n, normal) { n = it }
                if (foil > 0) CountRow("✦ Foil", f, foil) { f = it }
            }
        },
        confirmButton = { Button(onClick = { onMove(n, f) }, enabled = n + f > 0) { Text("Move ${n + f}") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CountRow(label: String, value: Int, max: Int, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) { if ((text.toIntOrNull() ?: 0) != value) text = value.toString() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text("of $max", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { onChange(value - 1) }, enabled = value > 0) { Icon(Icons.Default.Remove, "One less") }
        OutlinedTextField(
            value = text,
            onValueChange = { t ->
                val digits = t.filter { it.isDigit() }.take(4)
                text = digits
                onChange((digits.toIntOrNull() ?: 0).coerceIn(0, max))
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
            modifier = Modifier.width(64.dp),
        )
        IconButton(onClick = { onChange(value + 1) }, enabled = value < max) { Icon(Icons.Default.Add, "One more") }
        TextButton(onClick = { onChange(max) }, enabled = value < max) { Text("All") }
    }
}

@Composable
fun BasicLandsPanel(
    owned: Map<String, Int>,
    load: suspend (String) -> List<CardEntity>,
    onAdd: suspend (List<Pair<CardEntity, Int>>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var land by remember { mutableStateOf<String?>(null) }
    val prints = remember { mutableStateMapOf<String, List<CardEntity>>() }
    var failed by remember { mutableStateOf(false) }
    val counts = remember { mutableStateMapOf<String, Int>() }
    val picked = remember { mutableStateMapOf<String, CardEntity>() }
    var foil by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(land) {
        val name = land ?: return@LaunchedEffect
        if (name in prints) return@LaunchedEffect
        failed = false
        try {
            prints[name] = load(name)
        } catch (e: Exception) {
            failed = true
        }
    }
    val total = counts.values.sum()
    Column(modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BASIC_LANDS.forEach { name ->
                val n = picked.values.filter { it.name == name }.sumOf { counts[it.id] ?: 0 }
                FilterChip(selected = land == name, onClick = { land = name }, label = { Text(if (n > 0) "$name $n" else name) })
            }
        }
        val name = land
        val list = name?.let { prints[it] }
        when {
            name == null -> Text("Pick a land, then set how many of each printing to add.", Modifier.padding(vertical = 12.dp))
            failed -> Text("Could not load printings. Check connection.", Modifier.padding(vertical = 12.dp))
            list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    placeholder = { Text("Set, code, number or year") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                )
                val shown = remember(list, query) { list.filter { matchesPrinting(it, query) } }
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
                    items(shown, key = { it.id }) { p ->
                        val n = counts[p.id] ?: 0
                        val own = owned[p.id] ?: 0
                        ListItem(
                            leadingContent = { CardThumb(p.imageSmall, 40.dp) },
                            headlineContent = { Text(p.setName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text("${printingLabel(p)} · ${p.releasedAt.take(4)}" + if (own > 0) " · own $own" else "", maxLines = 1) },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { if (n > 0) counts[p.id] = n - 1 }, enabled = n > 0) { Icon(Icons.Default.Remove, "One less") }
                                    Text("$n", Modifier.widthIn(min = 24.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                                    IconButton(onClick = {
                                        counts[p.id] = n + 1
                                        picked[p.id] = p
                                    }) { Icon(Icons.Default.Add, "One more") }
                                }
                            },
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("✦ Foil", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = foil, onCheckedChange = { foil = it }, modifier = Modifier.padding(start = 8.dp))
            Text(message ?: "", Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
            Button(
                enabled = total > 0,
                onClick = {
                    val batch = counts.filterValues { it > 0 }.mapNotNull { (id, n) -> picked[id]?.let { it to n } }
                    val isFoil = foil
                    scope.launch {
                        onAdd(batch, isFoil)
                        counts.clear()
                        message = "Added ${batch.sumOf { it.second }} lands"
                    }
                },
            ) { Text(if (total > 0) "Add $total" else "Add") }
        }
    }
}
