@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.lands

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
import com.mikerspp.mtglibrary.ui.BasicLandsPanel

@Composable
fun LandsScreen(onBack: () -> Unit) {
    val repo = LocalContext.current.repo
    val owned by remember { repo.ownedCounts }.collectAsStateWithLifecycle(emptyMap())
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add basic lands") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        BasicLandsPanel(
            owned = owned,
            load = { repo.basicLandPrints(it) },
            onAdd = { batch, foil -> repo.addPrintings(batch, foil) },
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
