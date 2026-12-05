@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.card

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.PrintingList
import com.mikerspp.mtglibrary.ui.printingLabel
import kotlinx.coroutines.launch

@Composable
fun PrintsSheet(
    card: CardEntity,
    onDismiss: () -> Unit,
    addMode: Boolean = false,
    title: String = if (addMode) "Add a printing" else "Move to another printing",
    hint: String = if (addMode) "tap + to add a copy" else "tap one to move copies there",
    onPick: (CardEntity) -> Unit,
) {
    val context = LocalContext.current
    val repo = context.repo
    val scope = rememberCoroutineScope()
    val owned by remember { repo.ownedCounts }.collectAsStateWithLifecycle(emptyMap())
    var prints by remember { mutableStateOf<List<CardEntity>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(card.oracleId) {
        try {
            prints = repo.prints(card.oracleId)
        } catch (e: Exception) {
            failed = true
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        val list = prints
        when {
            failed -> Text("Could not load printings. Check connection.", Modifier.padding(16.dp))
            list == null -> Box(
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            else -> PrintingList(
                prints = list,
                owned = owned,
                currentId = card.id,
                addMode = addMode,
                onPick = onPick,
                onAdd = { p, foil ->
                    scope.launch {
                        repo.addPrinting(p, foil)
                        Toast.makeText(context, "Added ${if (foil) "✦ " else ""}${printingLabel(p)}", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.padding(horizontal = 16.dp),
                hint = hint,
            )
        }
    }
}
