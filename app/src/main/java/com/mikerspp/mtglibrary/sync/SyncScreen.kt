@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.sync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.SYNC_PORT
import com.mikerspp.mtglibrary.appScope
import com.mikerspp.mtglibrary.syncClient
import kotlinx.coroutines.launch

private data class PairTarget(val host: String, val port: Int, val name: String?)

@Composable
fun SyncScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val client = context.syncClient
    val appScope = context.appScope
    val scope = rememberCoroutineScope()
    val found by remember { client.discover() }.collectAsStateWithLifecycle(emptyList())
    var target by remember { mutableStateOf<PairTarget?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sync with PC") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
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
            val pc = client.paired
            if (pc != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Computer, null)
                            Text(pc.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
                        }
                        Text("${pc.host}:${pc.port}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            if (client.live) "Live: connected" else "Live: waiting for PC…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (client.live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("Last sync: ${client.lastSyncText}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Button(
                    onClick = { scope.launch { message = client.sync(manual = true) } },
                    enabled = !client.syncing,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Sync now") }
                if (client.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
                (message ?: client.lastMessage)?.let { Text(it) }
                Text(
                    "While the app is open, changes sync both ways within seconds. If the PC is off, they wait and send when it's back.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        client.unpair()
                        message = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Unpair this PC") }
            } else {
                Text("1. Open MTG Library on your PC.\n2. Go to its Sync page.\n3. Tap your PC below and type the 6-digit code.")
                Text("PCs on this Wi-Fi", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                if (found.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Searching…", Modifier.padding(start = 12.dp))
                    }
                }
                found.forEach { f ->
                    val name = f.name.removePrefix("MTG Library on ")
                    ListItem(
                        modifier = Modifier.clickable { target = PairTarget(f.host, f.port, name) },
                        leadingContent = { Icon(Icons.Default.Computer, null) },
                        headlineContent = { Text(name) },
                        supportingContent = { Text("${f.host}:${f.port}") },
                    )
                }
                TextButton(onClick = { target = PairTarget("", SYNC_PORT, null) }) { Text("Enter PC address manually") }
                message?.let { Text(it) }
            }
        }
    }

    target?.let { t ->
        PairDialog(
            target = t,
            onDismiss = { target = null },
            onPair = { host, port, code, setError ->
                scope.launch {
                    val error = client.pair(host, port, code)
                    if (error == null) {
                        target = null
                        message = client.sync(manual = true)
                        client.startLive(appScope)
                    } else {
                        setError(error)
                    }
                }
            },
        )
    }
}

@Composable
private fun PairDialog(
    target: PairTarget,
    onDismiss: () -> Unit,
    onPair: (String, Int, String, (String) -> Unit) -> Unit,
) {
    var host by remember { mutableStateOf(target.host) }
    var port by remember { mutableStateOf(target.port.toString()) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val manual = target.name == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(target.name?.let { "Pair with $it" } ?: "Pair with PC") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (manual) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it.trim() },
                        singleLine = true,
                        label = { Text("PC address (e.g. 192.168.1.20)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit) },
                        singleLine = true,
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    singleLine = true,
                    label = { Text("6-digit code from the PC") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && code.length == 6 && host.isNotBlank() && port.isNotBlank(),
                onClick = {
                    busy = true
                    error = null
                    onPair(host, port.toIntOrNull() ?: SYNC_PORT, code) {
                        error = it
                        busy = false
                    }
                },
            ) { Text("Pair") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
