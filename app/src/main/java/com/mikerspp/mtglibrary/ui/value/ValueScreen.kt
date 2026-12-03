@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.value

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.DayValue
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.ChartSeries
import com.mikerspp.mtglibrary.ui.PriceHistory
import com.mikerspp.mtglibrary.ui.VALUE_NOTE

@Composable
fun ValueScreen(onBack: () -> Unit) {
    val repo = LocalContext.current.repo
    val owned by remember { repo.owned }.collectAsStateWithLifecycle(emptyList())
    var series by remember { mutableStateOf<List<DayValue>?>(null) }
    val money = Prices.main
    LaunchedEffect(owned, money) { series = repo.libraryValueHistory(money) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Library value") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val s = series
            if (s == null) {
                LinearProgressIndicator()
            } else {
                PriceHistory("Value over time", listOf(ChartSeries("Library", s)), money)
            }
            Text(VALUE_NOTE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Prices are saved once a day when the phone has internet, and when you tap Update prices.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
