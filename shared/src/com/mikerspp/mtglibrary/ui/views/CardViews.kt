package com.mikerspp.mtglibrary.ui.views

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.PriceTrend
import com.mikerspp.mtglibrary.ui.cardTrend
import com.mikerspp.mtglibrary.ui.trendColor
import com.mikerspp.mtglibrary.ui.trendText
import com.mikerspp.mtglibrary.ui.CARD_RATIO
import com.mikerspp.mtglibrary.ui.LocalHiResImages
import com.mikerspp.mtglibrary.ui.largeImage

enum class ViewMode(val label: String) {
    LIST("List"),
    GALLERY("Gallery"),
    BINDER("Binder"),
    SHELVES("Shelves"),
}

enum class CardSize(val label: String, val phoneColumns: Int, val galleryMin: Dp, val shelfPhone: Dp, val shelfWide: Dp) {
    SMALL("Small", 4, 130.dp, 84.dp, 130.dp),
    MEDIUM("Medium", 3, 185.dp, 104.dp, 175.dp),
    LARGE("Large", 2, 250.dp, 136.dp, 230.dp),
}

private val WIDE = 600.dp

enum class Grouping(val label: String) {
    TYPE("type"),
    COLOR("color"),
    SET("set"),
    MANA("mana value"),
}

data class CardItem(
    val key: String,
    val card: CardEntity,
    val quantity: Int,
    val warn: Boolean = false,
    val dim: Boolean = false,
    val foil: Int = 0,
    val selected: Boolean = false,
    val pending: Int = 0,
)

private val FOIL_SHEEN = Brush.linearGradient(
    listOf(
        Color(0x33FF6EC7),
        Color(0x33FFE066),
        Color(0x3366FFB3),
        Color(0x3366B3FF),
        Color(0x33C78BFF),
    )
)

interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

class ViewState(private val store: KeyValueStore, private val scope: String) {
    var mode by mutableStateOf(enumOr(store.get("$scope.mode"), ViewMode.LIST))
        private set
    var size by mutableStateOf(
        enumOr(
            store.get("$scope.size"),
            when (store.get("$scope.columns")?.toIntOrNull()) {
                2 -> CardSize.LARGE
                4 -> CardSize.SMALL
                else -> CardSize.MEDIUM
            },
        )
    )
        private set
    var grouping by mutableStateOf(enumOr(store.get("$scope.grouping"), Grouping.TYPE))
        private set

    fun updateMode(value: ViewMode) {
        mode = value
        store.put("$scope.mode", value.name)
    }

    fun cycleSize() {
        size = CardSize.entries[(size.ordinal + 1) % CardSize.entries.size]
        store.put("$scope.size", size.name)
    }

    fun updateGrouping(value: Grouping) {
        grouping = value
        store.put("$scope.grouping", value.name)
    }
}

private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default

private fun ViewMode.icon(): ImageVector = when (this) {
    ViewMode.LIST -> Icons.Default.Reorder
    ViewMode.GALLERY -> Icons.Default.GridView
    ViewMode.BINDER -> Icons.Default.AutoStories
    ViewMode.SHELVES -> Icons.Default.ViewCarousel
}

@Composable
fun ViewMenu(state: ViewState, trendToggle: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(state.mode.icon(), "Change view") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ViewMode.entries.forEach { m ->
                DropdownMenuItem(
                    text = { Text(m.label) },
                    leadingIcon = { Icon(m.icon(), null) },
                    trailingIcon = { if (state.mode == m) Icon(Icons.Default.Check, null) },
                    onClick = {
                        state.updateMode(m)
                        open = false
                    },
                )
            }
            if (trendToggle) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Price trend") },
                    trailingIcon = { if (PriceTrend.enabled) Icon(Icons.Default.Check, null) },
                    onClick = { PriceTrend.toggle() },
                )
            }
            if (state.mode == ViewMode.GALLERY || state.mode == ViewMode.SHELVES) {
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Card size: ${state.size.label}") }, onClick = { state.cycleSize() })
            }
            if (state.mode == ViewMode.SHELVES) {
                HorizontalDivider()
                Grouping.entries.forEach { g ->
                    DropdownMenuItem(
                        text = { Text("Group by ${g.label}") },
                        trailingIcon = { if (state.grouping == g) Icon(Icons.Default.Check, null) },
                        onClick = {
                            state.updateGrouping(g)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

private val DETECT_ORDER = listOf("Creature", "Land", "Planeswalker", "Battle", "Instant", "Sorcery", "Artifact", "Enchantment")
private val TYPE_ORDER = listOf("Creature", "Planeswalker", "Battle", "Instant", "Sorcery", "Artifact", "Enchantment", "Land", "Other")
private val COLOR_NAMES = mapOf('W' to "White", 'U' to "Blue", 'B' to "Black", 'R' to "Red", 'G' to "Green")
private val COLOR_ORDER = listOf("White", "Blue", "Black", "Red", "Green", "Multicolor", "Colorless")

fun primaryType(typeLine: String): String {
    val front = typeLine.substringBefore("//").substringBefore("—")
    return DETECT_ORDER.firstOrNull { front.contains(it, ignoreCase = true) } ?: "Other"
}

fun typeRank(typeLine: String): Int = TYPE_ORDER.indexOf(primaryType(typeLine))

private fun colorGroup(colors: String): String = when {
    colors.isEmpty() -> "Colorless"
    colors.length > 1 -> "Multicolor"
    else -> COLOR_NAMES[colors[0]] ?: "Colorless"
}

fun groupItems(items: List<CardItem>, grouping: Grouping): List<Pair<String, List<CardItem>>> = when (grouping) {
    Grouping.TYPE -> items.groupBy { primaryType(it.card.typeLine) }.toList()
        .sortedBy { TYPE_ORDER.indexOf(it.first) }
    Grouping.COLOR -> items.groupBy { colorGroup(it.card.colors) }.toList()
        .sortedBy { COLOR_ORDER.indexOf(it.first) }
    Grouping.SET -> items.groupBy { it.card.setName }.toList()
        .sortedByDescending { (_, list) -> list.maxOf { it.card.releasedAt } }
    Grouping.MANA -> items.groupBy { if (it.card.cmc >= 7) 7 else it.card.cmc.toInt() }.toList()
        .sortedBy { it.first }
        .map { (mv, list) -> (if (mv == 7) "Mana value 7+" else "Mana value $mv") to list }
}

@Composable
fun CardCollection(
    items: List<CardItem>,
    state: ViewState,
    onOpen: (CardItem) -> Unit,
    modifier: Modifier = Modifier,
    pinned: Pair<String, List<CardItem>>? = null,
    listSections: Boolean = false,
    emptyText: String? = null,
    bottomPadding: Dp = 88.dp,
    onSelect: ((CardItem) -> Unit)? = null,
    row: @Composable (CardItem) -> Unit,
) {
    val selecting = items.any { it.selected } || pinned?.second?.any { it.selected } == true
    val all = remember(items, pinned) { (pinned?.second ?: emptyList()) + items }
    if (all.isEmpty()) {
        if (emptyText != null) Text(emptyText, modifier.padding(24.dp))
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE
        when (state.mode) {
            ViewMode.LIST -> {
                val sections = remember(items, pinned, listSections) {
                    buildList {
                        if (pinned != null) add(pinned)
                        if (listSections) addAll(groupItems(items, Grouping.TYPE)) else add("" to items)
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
                    sections.forEach { (title, list) ->
                        if (title.isNotEmpty()) {
                            item(key = "header-$title") { SectionHeader(title, list.sumOf { it.quantity }) }
                        }
                        items(list, key = { it.key }) { row(it) }
                    }
                }
            }
            ViewMode.GALLERY -> LazyVerticalGrid(
                columns = if (wide) GridCells.Adaptive(state.size.galleryMin) else GridCells.Fixed(state.size.phoneColumns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomPadding),
                horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 8.dp),
            ) {
                items(all, key = { it.key }) { CardTile(it, Modifier.fillMaxWidth(), onOpen, onSelect, selecting) }
            }
            ViewMode.BINDER -> BinderView(all, onOpen, onSelect, selecting, spread = wide, bottomPadding = if (bottomPadding > 40.dp) 72.dp else 8.dp)
            ViewMode.SHELVES -> {
                val groups = remember(items, pinned, state.grouping) {
                    listOfNotNull(pinned) + groupItems(items, state.grouping)
                }
                val tile = if (wide) state.size.shelfWide else state.size.shelfPhone
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
                    items(groups, key = { it.first }) { (title, list) ->
                        Column {
                            SectionHeader(title, list.sumOf { it.quantity })
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 8.dp),
                            ) {
                                items(list, key = { it.key }) { CardTile(it, Modifier.width(tile), onOpen, onSelect, selecting) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Text(
        "$title ($count)",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardTile(
    item: CardItem,
    modifier: Modifier,
    onOpen: (CardItem) -> Unit,
    onSelect: ((CardItem) -> Unit)? = null,
    selecting: Boolean = false,
) {
    val shape = RoundedCornerShape(6.dp)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val outline = when {
        item.selected -> Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
        item.warn -> Modifier.border(2.dp, MaterialTheme.colorScheme.error, shape)
        else -> Modifier
    }
    Box(
        modifier
            .aspectRatio(CARD_RATIO)
            .alpha(if (item.dim) 0.5f else 1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(outline)
            .hoverable(interaction)
            .combinedClickable(
                onClick = { onOpen(item) },
                onLongClick = onSelect?.let { select -> { select(item) } },
            )
    ) {
        val hiRes = LocalHiResImages.current
        val url = (if (hiRes) largeImage(item.card.imageNormal) else item.card.imageNormal) ?: item.card.imageSmall
        if (url == null) {
            Text(
                item.card.name,
                Modifier
                    .align(Alignment.Center)
                    .padding(6.dp),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = item.card.name,
                contentScale = ContentScale.Crop,
                filterQuality = if (hiRes) FilterQuality.High else FilterQuality.Low,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (item.foil > 0) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(FOIL_SHEEN)
            )
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                contentColor = Color(0xFFFFE066),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp),
            ) {
                Text(
                    if (item.foil == item.quantity) "✦ foil" else "✦ ${item.foil}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        cardTrend(item.card, item.foil > 0 && item.foil >= item.quantity)?.let { pct ->
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(4.dp),
            ) {
                Text(
                    trendText(pct),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (pct < 0) Color(0xFFFF8A80) else trendColor(pct),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (item.pending > 0) {
            Surface(
                color = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp),
            ) {
                Text(
                    "⇄ ${item.pending}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (item.quantity != 1) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp),
            ) {
                Text(
                    "×${item.quantity}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (onSelect != null && (selecting || hovered || item.selected)) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (item.selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f))
                    .border(2.dp, Color.White, CircleShape)
                    .clickable { onSelect(item) },
                contentAlignment = Alignment.Center,
            ) {
                if (item.selected) {
                    Icon(Icons.Default.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun BinderView(
    items: List<CardItem>,
    onOpen: (CardItem) -> Unit,
    onSelect: ((CardItem) -> Unit)?,
    selecting: Boolean,
    spread: Boolean,
    bottomPadding: Dp,
) {
    val perPage = 9
    val pagesPerView = if (spread) 2 else 1
    val totalPages = maxOf((items.size + perPage - 1) / perPage, 1)
    val views = (totalPages + pagesPerView - 1) / pagesPerView
    val pager = rememberPagerState { views }
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = bottomPadding)
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { view ->
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val gap = if (spread) 10.dp else 6.dp
                val spine = if (spread) 28.dp else 0.dp
                val pageWidth = (maxWidth - spine * (pagesPerView - 1)) / pagesPerView
                val tile = minOf((pageWidth - gap * 2) / 3, ((maxHeight - gap * 2) / 3) * CARD_RATIO)
                Row(horizontalArrangement = Arrangement.spacedBy(spine), verticalAlignment = Alignment.CenterVertically) {
                    for (p in 0 until pagesPerView) {
                        val page = view * pagesPerView + p
                        if (page < totalPages) {
                            BinderPage(items, page, tile, gap, onOpen, onSelect, selecting)
                        }
                    }
                }
            }
        }
        val first = pager.currentPage * pagesPerView + 1
        val last = minOf(first + pagesPerView - 1, totalPages)
        Text(
            if (first == last) "Page $first of $totalPages" else "Pages $first–$last of $totalPages",
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 4.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun BinderPage(
    items: List<CardItem>,
    page: Int,
    tile: Dp,
    gap: Dp,
    onOpen: (CardItem) -> Unit,
    onSelect: ((CardItem) -> Unit)?,
    selecting: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (r in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (c in 0 until 3) {
                    val i = page * 9 + r * 3 + c
                    if (i < items.size) {
                        CardTile(items[i], Modifier.width(tile), onOpen, onSelect, selecting)
                    } else {
                        Box(
                            Modifier
                                .width(tile)
                                .aspectRatio(CARD_RATIO)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
        }
    }
}
