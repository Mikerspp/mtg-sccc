package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.Filters
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.applyFilters
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.parseFriendCards
import com.mikerspp.mtglibrary.data.setsOf
import com.mikerspp.mtglibrary.data.subtypeCounts
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.data.value
import com.mikerspp.mtglibrary.desktop.FriendLib
import com.mikerspp.mtglibrary.desktop.Lib
import com.mikerspp.mtglibrary.ui.FilterFields
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

class FriendView {
    var friendId by mutableStateOf<String?>(null)
    var filters by mutableStateOf(Filters())
    var wantedOnly by mutableStateOf(false)
    var cards by mutableStateOf<List<OwnedCard>>(emptyList())
}

fun friendRows(view: FriendView, lib: Lib): List<OwnedCard> =
    applyFilters(view.cards, view.filters).filter { !view.wantedOnly || it.card.oracleId in lib.wants }

@Composable
fun FriendsTab(
    friends: List<FriendLib>,
    friend: FriendLib?,
    lib: Lib,
    view: FriendView,
    rows: List<OwnedCard>,
    ownedBy: Map<String?, Int>,
    selected: String?,
    onOpen: (OwnedCard) -> Unit,
) {
    LaunchedEffect(friend?.friendId, friend?.receivedAt) {
        view.cards = friend?.let { f ->
            withContext(Dispatchers.Default) {
                runCatching { parseFriendCards(f.json) }.getOrDefault(emptyList()).map { OwnedCard(it.card, it.normal, it.foil, true, 0) }
            }
        }.orEmpty()
    }
    if (friend == null) {
        Text(
            "No friend libraries yet. When a friend shares their library with your phone, it syncs here.",
            Modifier.padding(24.dp),
        )
        return
    }
    val all = view.cards
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(250.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text("Filters", style = MaterialTheme.typography.titleMedium)
            FilterFields(view.filters, setsOf(all), subtypeCounts(all.map { it.card }, view.filters.types), null, null) { view.filters = it }
        }
        VerticalDivider()
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                friends.forEach { f ->
                    FilterChip(selected = f.friendId == friend.friendId, onClick = { view.friendId = f.friendId }, label = { Text(f.name) })
                }
            }
            Text(
                "${rows.sumOf { it.total }} cards · ${rows.size} unique · ${format(rows.sumOf { it.value })} · updated " +
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(friend.receivedAt)),
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = view.filters.query,
                    onValueChange = { view.filters = view.filters.copy(query = it) },
                    singleLine = true,
                    placeholder = { Text(if (view.filters.rulesText) "Search name or rules text" else "Search by name") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    modifier = Modifier.weight(1f),
                )
                val wanted = remember(all, lib.wants) { all.count { it.card.oracleId in lib.wants } }
                FilterChip(
                    selected = view.wantedOnly,
                    onClick = { view.wantedOnly = !view.wantedOnly },
                    label = { Text("On my wishlist ($wanted)") },
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            if (rows.isEmpty()) {
                Text(if (all.isEmpty()) "${friend.name} shared an empty library." else "No cards match.", Modifier.padding(24.dp))
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(rows, key = { it.card.id }) { o ->
                        StagedItem(
                            o.card,
                            o.quantity,
                            o.foilQuantity,
                            wanted = o.card.oracleId in lib.wants,
                            owned = ownedBy[o.card.oracleId] ?: 0,
                            selected = o.card.id == selected,
                        ) { onOpen(o) }
                    }
                }
            }
        }
    }
}
