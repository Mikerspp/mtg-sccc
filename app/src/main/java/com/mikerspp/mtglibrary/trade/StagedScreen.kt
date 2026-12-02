@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.trade

import com.mikerspp.mtglibrary.data.price
import com.mikerspp.mtglibrary.data.format
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.tradeStore
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.FOIL_GOLD
import com.mikerspp.mtglibrary.ui.NameDialog
import com.mikerspp.mtglibrary.ui.euro
import kotlinx.coroutines.launch

private fun StagedCardView.worth(): Double =
    quantity * (card.price() ?: 0.0) + foilQuantity * (card.price(foil = true) ?: 0.0)

@Composable
fun StagedScreen(id: String, onBack: () -> Unit, onCard: (String) -> Unit) {
    val context = LocalContext.current
    val store = context.tradeStore
    val scope = rememberCoroutineScope()
    val staged by remember(id) { store.stagedFlow(id) }.collectAsStateWithLifecycle(null)
    val cards by remember(id) { store.stagedCards(id) }.collectAsStateWithLifecycle(emptyList())
    val wants by store.wantIds.collectAsStateWithLifecycle(emptySet())
    val owned by context.repo.owned.collectAsStateWithLifecycle(emptyList())
    val ownedBy = remember(owned) { owned.groupBy { it.card.oracleId }.mapValues { (_, l) -> l.sumOf { it.total } } }
    var query by remember { mutableStateOf("") }
    var wantsOnly by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val wantedCount = remember(cards, wants) { cards.count { it.card.oracleId in wants } }
    val list = remember(cards, wants, query, wantsOnly) {
        val q = query.trim()
        cards.filter { (q.isEmpty() || it.card.name.contains(q, ignoreCase = true)) && (!wantsOnly || it.card.oracleId in wants) }
            .sortedWith(compareBy({ it.card.oracleId !in wants }, { it.card.name.lowercase() }))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(staged?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${cards.sumOf { it.quantity + it.foilQuantity }} cards · ${format(cards.sumOf { it.worth() })}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { rename = true }, enabled = staged != null) { Icon(Icons.Default.Edit, "Rename") }
                    IconButton(onClick = { confirmClear = true }, enabled = staged != null) { Icon(Icons.Default.Delete, "Clear") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search by name") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
            )
            FilterChip(
                selected = wantsOnly,
                onClick = { wantsOnly = !wantsOnly },
                label = { Text("On my wishlist ($wantedCount)") },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list, key = { it.card.id }) { c ->
                    StagedRow(c, c.card.oracleId in wants, ownedBy[c.card.oracleId] ?: 0) {
                        Browse.ids = list.map { it.card.id }
                        onCard(c.card.id)
                    }
                }
            }
        }
    }

    if (rename) {
        NameDialog(title = "Rename", initial = staged?.name ?: "", onDismiss = { rename = false }) { name ->
            scope.launch { store.renameStaged(id, name) }
            rename = false
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            title = "Clear this staged binder?",
            text = "Removes ${staged?.name ?: "it"} from Staged. Your library and binder are not touched.",
            confirm = "Clear",
            onDismiss = { confirmClear = false },
        ) {
            confirmClear = false
            scope.launch {
                store.deleteStaged(id)
                onBack()
            }
        }
    }
}

@Composable
private fun StagedRow(c: StagedCardView, wanted: Boolean, owned: Int, onClick: () -> Unit) {
    val highlight = if (wanted) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f) else Color.Transparent
    ListItem(
        modifier = Modifier
            .background(highlight)
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { CardThumb(c.card.imageSmall) },
        overlineContent = if (wanted) {
            { Text("On your wishlist", color = MaterialTheme.colorScheme.tertiary) }
        } else {
            null
        },
        headlineContent = { Text(c.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                "${c.card.setCode.uppercase()} #${c.card.collectorNumber}" + if (owned > 0) " · You own $owned" else "",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (c.foilQuantity > 0) {
                        Text("✦${c.foilQuantity} ", style = MaterialTheme.typography.labelLarge, color = FOIL_GOLD)
                    }
                    Text("×${c.quantity + c.foilQuantity}", style = MaterialTheme.typography.titleMedium)
                }
                Text(format(c.card.price()), style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}
