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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.deckForPlaytest
import com.mikerspp.mtglibrary.data.isCommander
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.PlaytestState
import com.mikerspp.mtglibrary.ui.PlaytestTable

class PlaytestHolder : ViewModel() {
    val state = PlaytestState()
}

@Composable
fun PlaytestScreen(deckId: Long, onBack: () -> Unit) {
    val repo = LocalContext.current.repo
    val deck by remember { repo.deckFlow(deckId) }.collectAsStateWithLifecycle(null)
    val lines by remember { repo.deckLines(deckId) }.collectAsStateWithLifecycle(emptyList())
    val state = viewModel { PlaytestHolder() }.state
    val d = deck
    LaunchedEffect(d, lines) {
        if (d == null || lines.isEmpty() || state.game != null) return@LaunchedEffect
        val (library, commanders) = deckForPlaytest(DeckReport(lines, d.format, d.commander1, d.commander2))
        state.start(library, commanders, d.isCommander)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Playtest · ${d?.name.orEmpty()}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        PlaytestTable(state, Modifier.padding(padding).fillMaxSize())
    }
}
