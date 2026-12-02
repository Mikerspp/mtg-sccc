package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_MAYBE
import com.mikerspp.mtglibrary.data.BRACKET_NAMES
import com.mikerspp.mtglibrary.data.BracketResult
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Combo
import com.mikerspp.mtglibrary.data.ComboResult
import com.mikerspp.mtglibrary.data.DeckInsights
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.Role
import com.mikerspp.mtglibrary.data.Spellbook
import com.mikerspp.mtglibrary.data.bracketIssues
import com.mikerspp.mtglibrary.data.bracketTagLabel
import com.mikerspp.mtglibrary.data.combineIdentity
import com.mikerspp.mtglibrary.data.edhrecUrl
import com.mikerspp.mtglibrary.data.minimumBracket
import com.mikerspp.mtglibrary.data.sameCardName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        content()
    }
    HorizontalDivider()
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun DeckDashboard(
    report: DeckReport,
    owned: List<OwnedCard>,
    targetBracket: Int?,
    spellbook: Spellbook,
    onTarget: (Int?) -> Unit,
    onAdd: (CardEntity) -> Unit,
    onAddByName: suspend (String) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val insights = remember(report) { DeckInsights(report) }
    val suggestions = remember(insights, owned) { insights.suggestions(owned) }

    val commanders = report.commanders.map { it.card.name to 1 }
    val main = report.board(BOARD_MAIN).filter { !report.isCommander(it) }.map { it.card.name to it.quantity }
    val deckNames = remember(report) { report.lines.filter { it.board != BOARD_MAYBE }.map { it.card.name } }
    val ownedNames = remember(owned) { owned.map { it.card.name } }
    fun inDeck(name: String) = deckNames.any { sameCardName(it, name) }
    fun owns(name: String) = ownedNames.any { sameCardName(it, name) }

    var reload by remember { mutableIntStateOf(0) }
    var combos by remember { mutableStateOf<ComboResult?>(null) }
    var bracket by remember { mutableStateOf<BracketResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var libraryCombos by remember { mutableStateOf<List<Combo>?>(null) }
    var libraryLoading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(commanders, main, reload) {
        if (main.isEmpty() && commanders.isEmpty()) return@LaunchedEffect
        delay(600)
        loading = true
        error = null
        try {
            combos = spellbook.combos(commanders, main)
            if (report.commanderFormat) bracket = spellbook.bracket(commanders, main)
        } catch (e: Exception) {
            error = e.message?.takeIf { it.startsWith("Commander Spellbook") } ?: "Could not reach Commander Spellbook. Check the connection."
        }
        loading = false
    }

    fun addNamed(name: String) {
        scope.launch {
            status = try {
                if (onAddByName(name)) "Added $name to the maybeboard" else "$name not found"
            } catch (e: Exception) {
                "Could not add $name. Check the connection."
            }
        }
    }

    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                DeckSummaryLine(report, onMissing = {})
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reload++ }) { Text("Retry") }
                }
                status?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            }
            HorizontalDivider()
        }

        if (report.commanderFormat) {
            item { PowerSection(bracket, targetBracket, insights.roles[Role.TUTOR] ?: 0, onTarget) }
        }

        item {
            Section("Combos") {
                val c = combos
                when {
                    c == null && !loading -> Muted("Combos come from Commander Spellbook and need internet.")
                    c != null -> {
                        Text("In this deck (${c.included.size})", style = MaterialTheme.typography.titleSmall)
                        if (c.included.isEmpty()) Muted("No known combos yet.")
                        c.included.forEach { ComboRow(it, ::inDeck, ::owns, null) }
                        HorizontalDivider()
                        Text("One card away (${c.almostIncluded.size})", style = MaterialTheme.typography.titleSmall)
                        if (c.almostIncluded.isEmpty()) Muted("None.")
                        c.almostIncluded
                            .sortedByDescending { combo -> combo.cards.filter { !inDeck(it) }.count { owns(it) } }
                            .take(40)
                            .forEach { ComboRow(it, ::inDeck, ::owns, ::addNamed) }
                    }
                }
                HorizontalDivider()
                val lib = libraryCombos
                if (lib == null) {
                    OutlinedButton(
                        onClick = {
                            libraryLoading = true
                            scope.launch {
                                val colors = if (report.hasCommander) report.identity else combineIdentity(report.board(BOARD_MAIN).map { it.card.colorIdentity })
                                val anyColor = !report.hasCommander && colors.isEmpty()
                                val pool = owned.map { it.card }
                                    .filter { anyColor || it.colorIdentity.all { ch -> ch in colors } }
                                    .distinctBy { it.oracleId }
                                    .map { it.name to 1 }
                                libraryCombos = try {
                                    val known = combos?.included?.map { it.id }?.toSet().orEmpty()
                                    spellbook.combos(commanders, (main + pool).distinctBy { it.first }).included.filter { it.id !in known }
                                } catch (e: Exception) {
                                    status = "Could not reach Commander Spellbook."
                                    null
                                }
                                libraryLoading = false
                            }
                        },
                        enabled = !libraryLoading,
                    ) { Text(if (libraryLoading) "Searching…" else "Find combos in my library") }
                } else {
                    Text("Possible with your library (${lib.size})", style = MaterialTheme.typography.titleSmall)
                    if (lib.isEmpty()) Muted("No other combos with the cards you own.")
                    lib.take(40).forEach { ComboRow(it, ::inDeck, ::owns, ::addNamed) }
                }
            }
        }

        item { RolesSection(insights) }
        item { ThemeSection(insights, report) { uriHandler.openUri(it) } }
        item { Section("Curve and types") { DeckStatsContent(report) } }

        item {
            Section("Upgrades from your library") {
                if (suggestions.isEmpty()) Muted("No picks. Nothing you own fills a gap or fits the theme.")
                else Muted("Cards you own that fill a gap or fit the theme. Tap + to add to the maybeboard.")
            }
        }
        items(suggestions, key = { it.card.oracleId }) { s ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CardThumb(s.card.imageSmall, 32.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(s.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Muted(s.reasons.joinToString(" · "))
                }
                IconButton(onClick = {
                    onAdd(s.card)
                    status = "Added ${s.card.name} to the maybeboard"
                }) { Icon(Icons.Default.Add, "Add to maybeboard") }
            }
        }
        item {
            Muted("Roles and themes are read from card text, so a few cards may be miscounted. Combos and bracket data: Commander Spellbook.")
        }
    }
}

@Composable
private fun PowerSection(bracket: BracketResult?, target: Int?, tutors: Int, onTarget: (Int?) -> Unit) {
    Section("Power level") {
        if (bracket != null) {
            val min = minimumBracket(bracket)
            Text("Bracket $min or higher (${BRACKET_NAMES[min - 1]})", style = MaterialTheme.typography.titleSmall)
            Muted("Commander Spellbook tag: ${bracketTagLabel(bracket.tag)}")
        } else {
            Muted("Bracket check needs internet.")
        }
        Text("Target bracket", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { n ->
                FilterChip(
                    selected = target == n,
                    onClick = { onTarget(if (target == n) null else n) },
                    label = { Text("$n ${BRACKET_NAMES[n - 1]}") },
                )
            }
        }
        if (bracket != null && target != null) {
            val issues = bracketIssues(bracket, target, tutors)
            if (issues.isEmpty()) {
                Text("Fits Bracket $target.", color = MaterialTheme.colorScheme.primary)
            } else {
                issues.forEach { Text(it.text, color = if (it.hard) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary) }
            }
        }
        if (bracket != null) {
            listOf(
                "Game Changers" to bracket.gameChangers,
                "Mass land denial" to bracket.massLandDenial,
                "Extra turns" to bracket.extraTurns,
                "Two-card combos" to bracket.twoCardCombos.map { it.cards.joinToString(" + ") },
            ).forEach { (label, names) ->
                if (names.isNotEmpty()) {
                    Text("$label (${names.size})", style = MaterialTheme.typography.titleSmall)
                    Muted(names.joinToString(" · "))
                }
            }
        }
        Muted("Tutors: $tutors")
    }
}

@Composable
private fun ComboRow(c: Combo, inDeck: (String) -> Boolean, owns: (String) -> Boolean, onAdd: ((String) -> Unit)?) {
    var open by remember(c.id) { mutableStateOf(false) }
    val error = MaterialTheme.colorScheme.error
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(vertical = 6.dp),
    ) {
        Text(
            buildAnnotatedString {
                c.cards.forEachIndexed { i, n ->
                    if (i > 0) append(" + ")
                    if (inDeck(n)) append(n) else withStyle(SpanStyle(color = error, fontWeight = FontWeight.Bold)) { append(n) }
                }
            },
        )
        Muted((c.produces.take(3) + bracketTagLabel(c.bracketTag)).filter { it.isNotEmpty() }.joinToString(" · "))
        c.cards.filter { !inDeck(it) }.forEach { n ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (owns(n)) "You own $n" else "Missing $n",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (owns(n)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (onAdd != null) TextButton(onClick = { onAdd(n) }) { Text("Add to maybe") }
            }
        }
        if (open) {
            if (c.prerequisites.isNotBlank()) Text(c.prerequisites, style = MaterialTheme.typography.bodySmall)
            if (c.description.isNotBlank()) Text(c.description, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RolesSection(insights: DeckInsights) {
    Section("Roles") {
        RoleRow("Lands", insights.lands, insights.landTarget.min, insights.landTarget.max)
        Role.entries.forEach { role ->
            val t = insights.targets[role]
            RoleRow(role.label, insights.roles[role] ?: 0, t?.min, t?.max)
        }
        if (insights.targets.isNotEmpty()) Muted("Aims are a common Commander guideline, not rules.")
        if (insights.stale > 0) Muted("${insights.stale} cards are still loading their text. Counts update when they arrive.")
    }
}

@Composable
private fun RoleRow(label: String, count: Int, min: Int?, max: Int?) {
    val color = when {
        min != null && count < min -> MaterialTheme.colorScheme.error
        max != null && count > max -> MaterialTheme.colorScheme.tertiary
        min != null -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        if (min != null && max != null) {
            LinearProgressIndicator(
                progress = { (count.toFloat() / max).coerceIn(0f, 1f) },
                color = color,
                modifier = Modifier.width(80.dp).padding(end = 8.dp),
            )
        }
        Text("$count", color = color, fontWeight = FontWeight.Bold)
        Text(if (min != null && max != null) "  aim $min–$max" else "", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ThemeSection(insights: DeckInsights, report: DeckReport, open: (String) -> Unit) {
    Section("Theme") {
        val share = insights.onThemeShare
        if (share != null) {
            Text("${Math.round(share * 100)}% of the deck fits the commander", style = MaterialTheme.typography.titleSmall)
            val parts = insights.commanderThemes.map { it.name } + insights.tribes
            Muted("Commander themes: ${parts.joinToString(", ")}")
        } else if (report.hasCommander) {
            Muted("No clear theme found in the commander's text.")
        }
        if (insights.themes.isEmpty()) Muted("No themes found yet.")
        insights.themes.take(8).forEach { t ->
            Row(Modifier.fillMaxWidth()) {
                Text(t.name + if (t.commander) " ★" else "", Modifier.weight(1f))
                Text("${t.count}")
            }
        }
        if (insights.topTypes.isNotEmpty()) {
            Muted("Creature types: " + insights.topTypes.joinToString(" · ") { "${it.first} ${it.second}" })
        }
        report.commanders.firstOrNull()?.let { c ->
            TextButton(onClick = { open(edhrecUrl(c.card.name)) }) { Text("Open ${c.card.name.substringBefore(" // ")} on EDHREC") }
        }
    }
}
