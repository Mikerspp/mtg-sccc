package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Repository
import com.mikerspp.mtglibrary.repo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Currency

const val CARD_RATIO = 63f / 88f

object Browse {
    var ids: List<String> = emptyList()
}

private val MANA_COLORS = mapOf(
    'W' to Color(0xFFE6D08C),
    'U' to Color(0xFF2F7FD1),
    'B' to Color(0xFF6A5D74),
    'R' to Color(0xFFD84A3A),
    'G' to Color(0xFF2E8B57),
)
private val COLORLESS = Color(0xFF9E9E9E)
val FOIL_GOLD = Color(0xFFC9A227)

fun manaColors(colors: String): List<Color> = colors.mapNotNull { MANA_COLORS[it] }.ifEmpty { listOf(COLORLESS) }

fun colorBrush(colors: String, alpha: Float): Brush {
    val list = manaColors(colors).map { it.copy(alpha = alpha) }
    return if (list.size == 1) SolidColor(list[0]) else Brush.horizontalGradient(list)
}

private val euroFormat: NumberFormat = NumberFormat.getCurrencyInstance().apply { currency = Currency.getInstance("EUR") }

fun euro(value: Double?): String = if (value == null) "—" else euroFormat.format(value)

@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (Repository) -> VM): VM {
    val repo = LocalContext.current.repo
    return viewModel(factory = viewModelFactory { initializer { create(repo) } })
}

@Composable
fun CardThumb(url: String?, width: Dp = 40.dp) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .width(width)
            .aspectRatio(CARD_RATIO)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
fun CardRow(card: CardEntity, quantity: Int, foil: Int = 0, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface)
            .background(colorBrush(card.colors, 0.22f))
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { CardThumb(card.imageSmall) },
        headlineContent = { Text(card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                "${card.setCode.uppercase()} #${card.collectorNumber} · ${card.typeLine}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (foil > 0) {
                        Text("✦$foil ", style = MaterialTheme.typography.labelLarge, color = FOIL_GOLD)
                    }
                    Text("×$quantity", style = MaterialTheme.typography.titleMedium)
                }
                Text(euro(card.priceEur), style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val currentOnDelete by rememberUpdatedState(onDelete)
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                currentOnDelete()
                true
            } else {
                false
            }
        },
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) { content() }
}

@Composable
fun AddByNameDialog(onDismiss: () -> Unit, addToLibrary: Boolean = true, onAdded: (CardEntity) -> Unit = {}) {
    val repo = LocalContext.current.repo
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var status by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        delay(300)
        suggestions = try {
            repo.autocomplete(query.trim())
        } catch (e: Exception) {
            emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add by name") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Card name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
                Column(
                    Modifier
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    suggestions.forEach { name ->
                        Text(
                            name,
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        status = "Adding…"
                                        status = try {
                                            val card = if (addToLibrary) repo.addByName(name) else repo.lookupByName(name)
                                            if (card == null) {
                                                "Not found"
                                            } else {
                                                onAdded(card)
                                                "Added ${card.name}"
                                            }
                                        } catch (e: Exception) {
                                            "Network error"
                                        }
                                    }
                                }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("Name") },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NewDeckDialog(onDismiss: () -> Unit, onCreate: (String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var commander by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New deck") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("Name") },
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Commander deck", Modifier.weight(1f))
                    Switch(checked = commander, onCheckedChange = { commander = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim(), commander) }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
