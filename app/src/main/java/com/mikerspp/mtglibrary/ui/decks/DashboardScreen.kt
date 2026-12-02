@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.decks

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.BOARD_MAYBE
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.FORMAT_NORMAL
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.spellbook
import com.mikerspp.mtglibrary.ui.DeckDashboard
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(deckId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = context.repo
    val scope = rememberCoroutineScope()
    val deck by remember { repo.deckFlow(deckId) }.collectAsStateWithLifecycle(null)
    val lines by remember { repo.deckLines(deckId) }.collectAsStateWithLifecycle(emptyList())
    val owned by remember { repo.owned }.collectAsStateWithLifecycle(emptyList())
    val d = deck
    val report = remember(lines, d) { DeckReport(lines, d?.format ?: FORMAT_NORMAL, d?.commander1, d?.commander2) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(d?.name ?: "Dashboard", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        if (d != null) {
            DeckDashboard(
                report = report,
                owned = owned,
                targetBracket = d.bracket,
                spellbook = context.spellbook,
                onTarget = { b -> scope.launch { repo.setBracket(deckId, b) } },
                onAdd = { c -> scope.launch { repo.addToDeck(deckId, c, 1, BOARD_MAYBE) } },
                onAddByName = { name ->
                    val card = repo.lookupByName(name)
                    if (card != null) repo.addToDeck(deckId, card, 1, BOARD_MAYBE)
                    card != null
                },
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            )
        }
    }
}
