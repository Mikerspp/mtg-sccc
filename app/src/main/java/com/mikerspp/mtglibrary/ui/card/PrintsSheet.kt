@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.card

import com.mikerspp.mtglibrary.data.price
import com.mikerspp.mtglibrary.data.format
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.matchesPrinting
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.euro

@Composable
fun PrintsSheet(card: CardEntity, onDismiss: () -> Unit, onPick: (CardEntity) -> Unit) {
    val repo = LocalContext.current.repo
    var prints by remember { mutableStateOf<List<CardEntity>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(card.oracleId) {
        try {
            prints = repo.prints(card.oracleId)
        } catch (e: Exception) {
            failed = true
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Choose printing", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
        val list = prints
        when {
            failed -> Text("Could not load printings. Check connection.", Modifier.padding(16.dp))
            list == null -> Box(
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            else -> {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text("Set, code, number or year") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                )
                val shown = remember(list, query) { list.filter { matchesPrinting(it, query) } }
                Text(
                    "${shown.size} of ${list.size} printings",
                    Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(shown, key = { it.id }) { p ->
                        ListItem(
                            modifier = Modifier.clickable { onPick(p) },
                            leadingContent = { CardThumb(p.imageSmall, 48.dp) },
                            headlineContent = { Text(p.setName) },
                            supportingContent = { Text("${p.setCode.uppercase()} #${p.collectorNumber} · ${p.releasedAt.take(4)}") },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (p.id == card.id) Icon(Icons.Default.Check, "Current", tint = MaterialTheme.colorScheme.primary)
                                    Text(format(p.price()), Modifier.padding(start = 8.dp))
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
