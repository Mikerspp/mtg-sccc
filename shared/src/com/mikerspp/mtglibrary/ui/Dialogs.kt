package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import com.mikerspp.mtglibrary.data.CardEntity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("Name") },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NewDeckDialog(onDismiss: () -> Unit, onCreate: (String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var commander by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New deck") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("Name") },
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Commander deck", Modifier.weight(1f))
                    Switch(checked = commander, onCheckedChange = { commander = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim(), commander) }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun MoveCopiesDialog(target: String, normal: Int, foil: Int, onDismiss: () -> Unit, onMove: (Int, Int) -> Unit) {
    var n by remember { mutableStateOf(normal) }
    var f by remember { mutableStateOf(foil) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to $target") },
        text = {
            Column {
                Text("How many copies?")
                if (normal > 0) CountRow("Normal", n, normal) { n = it }
                if (foil > 0) CountRow("✦ Foil", f, foil) { f = it }
            }
        },
        confirmButton = { TextButton(onClick = { onMove(n, f) }, enabled = n + f > 0) { Text("Move") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CountRow(label: String, value: Int, max: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        IconButton(onClick = { onChange(value - 1) }, enabled = value > 0) { Icon(Icons.Default.Remove, "One less") }
        Text("$value of $max", Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center)
        IconButton(onClick = { onChange(value + 1) }, enabled = value < max) { Icon(Icons.Default.Add, "One more") }
    }
}

fun canBeCommander(card: CardEntity): Boolean {
    val front = card.typeLine.substringBefore("//")
    return front.contains("Legendary", ignoreCase = true) && front.contains("Creature", ignoreCase = true)
}

@Composable
fun MakeDeckDialog(
    count: Int,
    candidates: List<CardEntity>,
    onDismiss: () -> Unit,
    onCreate: (name: String, commander: Boolean, commanders: List<String>) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var commander by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(listOf<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New deck from $count cards") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("Deck name") },
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Commander deck", Modifier.weight(1f))
                    Switch(checked = commander, onCheckedChange = { commander = it })
                }
                if (commander) {
                    Text(
                        if (candidates.isEmpty()) "No legendary creatures in your selection. Set the commander later."
                        else "Commander (pick up to 2):",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Column(
                        Modifier
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        candidates.forEach { c ->
                            val on = c.oracleId in picked
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        picked = if (on) picked - c.oracleId else (picked + c.oracleId).takeLast(2)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = on, onCheckedChange = null)
                                Text(c.name)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name.trim(), commander, if (commander) picked else emptyList()) },
                enabled = name.isNotBlank(),
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun PickDeckDialog(count: Int, decks: List<Pair<String, String>>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add $count cards to…") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (decks.isEmpty()) Text("No decks yet. Use New deck instead.")
                decks.forEach { (key, deckName) ->
                    Text(
                        deckName,
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(key) }
                            .padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
