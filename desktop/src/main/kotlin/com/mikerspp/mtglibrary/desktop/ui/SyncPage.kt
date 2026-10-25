package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikerspp.mtglibrary.data.SYNC_PORT
import com.mikerspp.mtglibrary.desktop.Settings
import com.mikerspp.mtglibrary.desktop.SyncServer
import java.text.DateFormat
import java.util.Date

private fun formatTime(t: Long) =
    if (t == 0L) "never" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

@Composable
fun SyncPage(server: SyncServer, settings: Settings) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            now = System.currentTimeMillis()
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp)
            .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Sync with phone", style = MaterialTheme.typography.headlineMedium)

        server.error?.let {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pairing code", style = MaterialTheme.typography.titleMedium)
                Text(
                    server.code.chunked(3).joinToString(" "),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 48.sp,
                    letterSpacing = 4.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Each code works once.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { server.newCode() }) { Text("New code") }
                }
            }
        }

        Text(
            "On the phone: Library → ⋮ menu → Sync with PC → tap this PC → type the code.",
            style = MaterialTheme.typography.bodyLarge,
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("This PC: ${settings.pcName}", style = MaterialTheme.typography.titleSmall)
            val address = if (server.addresses.isEmpty()) "no network found" else server.addresses.joinToString("  ·  ") { "$it:$SYNC_PORT" }
            Text("Address: $address", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (server.running) "Listening on your home network." else "Not running.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (server.running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Text(
                "If the phone can't find this PC: allow MTG Library in Windows Firewall for private networks, " +
                    "and make sure your Wi-Fi is set as a Private network. You can also type the address on the phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text("Paired phones", style = MaterialTheme.typography.titleMedium)
        if (settings.devices.isEmpty()) {
            Text("None yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        settings.devices.values.sortedByDescending { it.pairedAt }.forEach { d ->
            val connected = now - (server.lastSeen[d.token] ?: 0L) < 40_000
            ListItem(
                leadingContent = {
                    Icon(
                        Icons.Default.PhoneAndroid,
                        null,
                        tint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                headlineContent = { Text(if (connected) "${d.name} · live now" else d.name) },
                supportingContent = { Text("Paired ${formatTime(d.pairedAt)} · Last sync ${formatTime(d.lastSync)}") },
                trailingContent = {
                    TextButton(
                        onClick = { settings.removeDevice(d.token) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Remove") }
                },
            )
        }

        if (server.events.isNotEmpty()) {
            Text("Recent activity", style = MaterialTheme.typography.titleMedium)
            server.events.take(12).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
