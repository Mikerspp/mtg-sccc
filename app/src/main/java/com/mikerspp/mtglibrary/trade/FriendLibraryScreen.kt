@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.trade

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mikerspp.mtglibrary.data.Filters
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.data.applyFilters
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.setsOf
import com.mikerspp.mtglibrary.data.subtypeCounts
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.data.value
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.tradeStore
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.CardRow
import com.mikerspp.mtglibrary.ui.FilterFields
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import kotlinx.coroutines.launch

class FriendLibraryState : ViewModel() {
    var name by mutableStateOf("")
    var cards by mutableStateOf<List<OwnedCard>?>(null)
    var filters by mutableStateOf(Filters())
    var onlyWanted by mutableStateOf(false)
}

@Composable
fun FriendLibraryScreen(friendId: String, onBack: () -> Unit, onCard: (String) -> Unit) {
    val context = LocalContext.current
    val store = context.tradeStore
    val scope = rememberCoroutineScope()
    val infos by remember { store.friendLibraries }.collectAsStateWithLifecycle(emptyMap())
    val wants by remember { store.wantIds }.collectAsStateWithLifecycle(emptySet())
    val info = infos[friendId]
    val state = viewModel { FriendLibraryState() }
    val name = state.name
    val cards = state.cards
    val filters = state.filters
    val onlyWanted = state.onlyWanted
    LaunchedEffect(friendId, info?.receivedAt) {
        state.name = store.friend(friendId)?.name ?: "Friend"
        state.cards = store.friendLibrary(friendId)?.map { OwnedCard(it.card, it.normal, it.foil, true, 0) }.orEmpty()
    }
    var sheet by remember { mutableStateOf(false) }
    val view = rememberViewState("friend")
    val all = cards.orEmpty()
    val shown = remember(all, filters, onlyWanted, wants, Prices.main) {
        applyFilters(all, filters).filter { !onlyWanted || it.card.oracleId in wants }
    }
    val wantedCount = remember(all, wants) { all.count { it.card.oracleId in wants } }
    val items = remember(shown) { shown.map { CardItem(it.card.id, it.card, it.total, foil = it.foilQuantity) } }
    val open: (CardItem) -> Unit = { item ->
        scope.launch {
            context.repo.cacheCard(item.card)
            Browse.ids = listOf(item.card.id)
            onCard(item.card.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("$name's library", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        info?.let { Text("Updated ${shortDate(it.receivedAt)}", style = MaterialTheme.typography.labelMedium) }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { ViewMenu(view) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            if (cards == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                return@Column
            }
            OutlinedTextField(
                value = filters.query,
                onValueChange = { state.filters = filters.copy(query = it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(if (filters.rulesText) "Search name or rules text" else "Search by name") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    IconButton(onClick = { sheet = true }) {
                        BadgedBox(badge = { if (filters.activeCount > 0) Badge { Text("${filters.activeCount}") } }) {
                            Icon(Icons.Default.FilterList, "Filters")
                        }
                    }
                },
                singleLine = true,
            )
            FilterChip(
                selected = onlyWanted,
                onClick = { state.onlyWanted = !onlyWanted },
                label = { Text("On my wishlist $wantedCount") },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                "${shown.sumOf { it.total }} cards · ${shown.size} unique · ${format(shown.sumOf { it.value })}",
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CardCollection(
                items = items,
                state = view,
                onOpen = open,
                emptyText = if (all.isEmpty()) "$name hasn't shared a library yet." else "No cards match.",
            ) { item ->
                CardRow(item.card, item.quantity, item.foil, onClick = { open(item) })
            }
        }
    }

    if (sheet) {
        ModalBottomSheet(onDismissRequest = { sheet = false }) {
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                FilterFields(filters, setsOf(all), subtypeCounts(all.map { it.card }, filters.types), null, null) { state.filters = it }
            }
        }
    }
}
