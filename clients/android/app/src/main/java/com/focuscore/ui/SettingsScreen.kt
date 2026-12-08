package com.focuscore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.focuscore.data.TimerStore
import com.focuscore.ui.theme.FocusColors
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.SyncStatusUi

@Composable
fun SettingsScreen(
    pomodoro: PomodoroViewModel,
    syncUi: SyncStatusUi,
    pairingFeedback: String? = null,
    onClearPairingFeedback: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onShowToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val syncSettingsRev by pomodoro.syncSettingsRevision
    val (savedServer, savedToken) = remember(syncSettingsRev) { TimerStore.syncSettings(context) }
    var server by remember { mutableStateOf(savedServer) }
    var token by remember { mutableStateOf(savedToken) }
    var localFeedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(syncSettingsRev) {
        val (latestServer, latestToken) = TimerStore.syncSettings(context)
        server = latestServer
        token = latestToken
    }

    LaunchedEffect(pairingFeedback) {
        if (pairingFeedback != null) {
            localFeedback = pairingFeedback
            onClearPairingFeedback()
        }
    }

    val trimmedServer = server.trim()
    val trimmedToken = token.trim()
    val urlValid = trimmedServer.isEmpty() ||
        trimmedServer.startsWith("http://") ||
        trimmedServer.startsWith("https://")
    val configured = trimmedServer.isNotEmpty() && trimmedToken.isNotEmpty() && urlValid

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                HeaderBlock(
                    eyebrow = "Options",
                    title = "Cross-device sync",
                    subtitle = "Local-first. Sync is optional and powers cross-device breaks.",
                )
            }
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Sync server",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            SyncStatusPill(syncUi)
                        }
                        FilledTonalButton(
                            onClick = onOpenScanner,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Scan QR code") }
                        OutlinedTextField(
                            value = server,
                            onValueChange = { server = it },
                            label = { Text("Server URL") },
                            placeholder = { Text("https://focuscore.example.com") },
                            isError = !urlValid,
                            supportingText = if (!urlValid) {
                                { Text("URL must start with http:// or https://") }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            label = { Text("Bearer token") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = urlValid,
                                onClick = {
                                    pomodoro.saveSyncSettings(trimmedServer, trimmedToken)
                                    localFeedback = if (configured) "Saved. Tap Sync now to connect." else "Saved. Sync stays off."
                                    onShowToast("Sync settings saved")
                                },
                                shape = RoundedCornerShape(8.dp),
                            ) { Text("Save") }
                            OutlinedButton(
                                enabled = configured && syncUi.status != "syncing",
                                onClick = {
                                    pomodoro.saveSyncSettings(trimmedServer, trimmedToken)
                                    pomodoro.syncNow()
                                    localFeedback = "Syncing with server…"
                                },
                                shape = RoundedCornerShape(8.dp),
                            ) { Text("Sync now") }
                            if (savedServer.isNotBlank() || trimmedServer.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        server = ""
                                        token = ""
                                        pomodoro.saveSyncSettings("", "")
                                        localFeedback = "Disconnected. Everything stays local."
                                    },
                                ) { Text("Disconnect") }
                            }
                        }
                        val statusDetail = when {
                            syncUi.status == "error" && !syncUi.error.isNullOrBlank() -> syncUi.error
                            syncUi.status == "synced" && syncUi.lastSyncedAt > 0L ->
                                "Synced ${relativeTime(syncUi.lastSyncedAt)}. Tasks and timer stay aligned across devices."
                            localFeedback != null -> localFeedback!!
                            else -> "The active timer and break appear on every connected device."
                        }
                        Text(
                            text = statusDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (syncUi.status == "error") {
                                FocusColors.errorAccent()
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncStatusPill(syncUi: SyncStatusUi) {
    val (label, bg, fg) = when (syncUi.status) {
        "synced" -> Triple("Synced", FocusColors.successSoft(), FocusColors.successAccent())
        "syncing" -> Triple("Syncing…", FocusColors.pauseSoft(), FocusColors.pauseAccent())
        "error" -> Triple("Sync error", FocusColors.errorSoft(), FocusColors.errorAccent())
        "not_synced" -> Triple(
            "Not synced",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        else -> Triple(
            "Local only",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
        )
    }
}
