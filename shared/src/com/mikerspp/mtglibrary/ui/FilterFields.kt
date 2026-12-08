@file:OptIn(ExperimentalLayoutApi::class)

package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.CARD_TYPES
import com.mikerspp.mtglibrary.data.Filters
import com.mikerspp.mtglibrary.data.TagRole

private val COLOR_CHIPS = listOf('W' to "White", 'U' to "Blue", 'B' to "Black", 'R' to "Red", 'G' to "Green", 'C' to "Colorless")

@Composable
fun FilterFields(
    f: Filters,
    sets: List<Pair<String, String>>,
    subtypes: List<Pair<String, Int>>,
    roleCounts: Map<TagRole, Int>?,
    roleStatus: String?,
    onChange: (Filters) -> Unit,
) {
    val gap = Arrangement.spacedBy(6.dp)
    Toggle("Search rules text", f.rulesText) { onChange(f.copy(rulesText = it)) }
    FilterLabel("Colors")
    FlowRow(horizontalArrangement = gap) {
        COLOR_CHIPS.forEach { (c, label) ->
            FilterChip(selected = c in f.colors, onClick = { onChange(f.copy(colors = f.colors.toggle(c))) }, label = { Text(label) })
        }
    }
    FilterLabel("Type")
    FlowRow(horizontalArrangement = gap) {
        FilterChip(selected = f.legendary, onClick = { onChange(f.copy(legendary = !f.legendary)) }, label = { Text("Legendary") })
        CARD_TYPES.forEach { t ->
            FilterChip(selected = t in f.types, onClick = { onChange(f.withType(t)) }, label = { Text(t) })
        }
    }
    FilterLabel("Subtype")
    if (f.types.isEmpty()) {
        Hint("Pick a type to see its subtypes: Aura, Equipment, Saga, Elf, Forest…")
    } else {
        val extra = f.subtypes.filter { s -> subtypes.none { it.first == s } }.map { it to 0 }
        val shown = (subtypes + extra).sortedBy { it.first.lowercase() }
        if (shown.isEmpty()) {
            Hint("No subtypes in these types.")
        } else {
            FlowRow(horizontalArrangement = gap) {
                shown.forEach { (t, n) ->
                    FilterChip(
                        selected = t in f.subtypes,
                        onClick = { onChange(f.copy(subtypes = f.subtypes.toggle(t))) },
                        label = { Text("$t $n") },
                    )
                }
            }
        }
    }
    if (roleCounts != null) {
        FilterLabel("TagRole")
        FlowRow(horizontalArrangement = gap) {
            TagRole.entries.forEach { r ->
                FilterChip(
                    selected = r in f.roles,
                    onClick = { onChange(f.copy(roles = f.roles.toggle(r))) },
                    label = { Text("${r.label} ${roleCounts[r] ?: 0}") },
                )
            }
        }
        Hint(roleStatus ?: "Roles come from Scryfall tags.")
    }
    FilterLabel("Mana value")
    FlowRow(horizontalArrangement = gap) {
        (0..7).forEach { n ->
            FilterChip(
                selected = f.mana == n,
                onClick = { onChange(f.copy(mana = if (f.mana == n) null else n)) },
                label = { Text(if (n == 7) "7+" else "$n") },
            )
        }
    }
    StatChips("Power", f.power) { onChange(f.copy(power = it)) }
    StatChips("Toughness", f.toughness) { onChange(f.copy(toughness = it)) }
    FilterLabel("Set")
    SetPicker(f, sets, onChange)
    Toggle("Printing not confirmed only", f.unconfirmed) { onChange(f.copy(unconfirmed = it)) }
    Toggle("Foils only", f.foilOnly) { onChange(f.copy(foilOnly = it)) }
    TextButton(onClick = { onChange(f.cleared()) }) { Text("Clear filters") }
}

@Composable
private fun StatChips(label: String, value: Int?, onChange: (Int?) -> Unit) {
    FilterLabel(label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (0..7).forEach { n ->
            FilterChip(
                selected = value == n,
                onClick = { onChange(if (value == n) null else n) },
                label = { Text(if (n == 7) "7+" else "$n") },
            )
        }
    }
}

@Composable
private fun SetPicker(f: Filters, sets: List<Pair<String, String>>, onChange: (Filters) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(f.set?.let { code -> sets.firstOrNull { it.first == code }?.second ?: code.uppercase() } ?: "All sets", maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("All sets") }, onClick = {
                onChange(f.copy(set = null))
                open = false
            })
            sets.forEach { (code, name) ->
                DropdownMenuItem(text = { Text("$name (${code.uppercase()})") }, onClick = {
                    onChange(f.copy(set = code))
                    open = false
                })
            }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun FilterLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value
