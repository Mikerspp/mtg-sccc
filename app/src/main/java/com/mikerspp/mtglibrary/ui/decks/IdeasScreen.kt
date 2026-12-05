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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.spellbook
import com.mikerspp.mtglibrary.ui.DeckIdeasPanel

@Composable
fun IdeasScreen(onBack: () -> Unit, onDeck: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = context.repo
    val owned by remember { repo.owned }.collectAsStateWithLifecycle(emptyList())
    val uses by remember { repo.deckUses }.collectAsStateWithLifecycle(emptyMap())
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Deck ideas") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        DeckIdeasPanel(
            owned = owned,
            deckUses = uses,
            loadCombos = { cards -> context.spellbook.libraryCombos(cards) },
            onCreate = { name, format, ids, commander ->
                onDeck(repo.createDeckWith(name, format.id, ids, listOfNotNull(commander)))
            },
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
