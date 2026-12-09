package com.focuscore.ui

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import com.focuscore.reminder.ReminderScheduler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.focuscore.data.TimerStore
import com.focuscore.ui.theme.FocusColors
import com.focuscore.viewmodel.PomodoroViewModel
import com.focuscore.viewmodel.SyncStatusUi

@Composable
fun SettingsScreen(
    pomodoro: PomodoroViewModel,
    syncUi: SyncStatusUi,
    isCompactShell: Boolean = true,
    breakLengthSeconds: Int = TimerStore.DEFAULT_BREAK_SECONDS,
    pairingFeedback: String? = null,
    onClearPairingFeedback: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onShowToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val syncSettingsRev by pomodoro.syncSettingsRevision
    val (savedServer, savedToken) = remember(syncSettingsRev) { TimerStore.syncSettings(context) }
    var server by remember { mutableStateOf(savedServer) }
    var token by remember { mutableStateOf(savedToken) }
    var localFeedback by remember { mutableStateOf<String?>(null) }

    var notificationsEnabled by remember {
        mutableStateOf(areAppNotificationsEnabled(context))
    }
    var exactAlarmsAllowed by remember {
        mutableStateOf(ReminderScheduler.canScheduleExact(context))
    }

    val appVersion = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.3.13"
        }.getOrDefault("0.3.13")
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = areAppNotificationsEnabled(context)
                exactAlarmsAllowed = ReminderScheduler.canScheduleExact(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isCompactShell) {
                item(key = "settings_title") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Local-first · Sync optional",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Group 1: Cross-device sync
            item(key = "sync_group") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SettingsBadgeIcon(
                                icon = FocusIcons.Sync,
                                tint = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Cross-device sync",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            SyncStatusPill(syncUi)
                        }

                        FilledTonalButton(
                            onClick = onOpenScanner,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                        ) {
                            Icon(
                                imageVector = FocusIcons.QrCode,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Scan QR code")
                        }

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
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            label = { Text("Bearer token") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = urlValid,
                                onClick = {
                                    pomodoro.saveSyncSettings(trimmedServer, trimmedToken)
                                    localFeedback = if (configured) {
                                        "Saved. Tap Sync now to connect."
                                    } else {
                                        "Saved. Sync stays off."
                                    }
                                    onShowToast("Sync settings saved")
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) { Text("Save") }

                            OutlinedButton(
                                enabled = configured && syncUi.status != "syncing",
                                onClick = {
                                    pomodoro.saveSyncSettings(trimmedServer, trimmedToken)
                                    pomodoro.syncNow()
                                    localFeedback = "Syncing with server…"
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) { Text("Sync now") }

                            if (savedServer.isNotBlank() || trimmedServer.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        server = ""
                                        token = ""
                                        pomodoro.saveSyncSettings("", "")
                                        localFeedback = "Disconnected. Everything stays local."
                                    },
                                    modifier = Modifier.heightIn(min = 44.dp),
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

            // Group 2: Notifications & Focus defaults
            item(key = "preferences_group") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsActionRow(
                            icon = FocusIcons.Timer,
                            title = "Notifications",
                            value = if (notificationsEnabled) "Enabled" else "Off",
                            onClick = {
                                val intent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                runCatching { context.startActivity(intent) }
                            },
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(start = 56.dp),
                            )
                            SettingsActionRow(
                                icon = FocusIcons.Bell,
                                title = "Exact reminders",
                                value = if (exactAlarmsAllowed) "Allowed" else "Inexact fallback",
                                onClick = {
                                    val intent = Intent(
                                        AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Uri.parse("package:${context.packageName}"),
                                    )
                                    runCatching { context.startActivity(intent) }
                                },
                            )
                        }
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(start = 56.dp),
                        )
                        val breakText = when (breakLengthSeconds) {
                            0 -> "Off"
                            else -> "${breakLengthSeconds / 60} min"
                        }
                        SettingsActionRow(
                            icon = FocusIcons.PomodoroTabOutline,
                            title = "Default break",
                            value = breakText,
                            onClick = {
                                val next = when (breakLengthSeconds) {
                                    0 -> 5 * 60
                                    5 * 60 -> 10 * 60
                                    else -> 0
                                }
                                pomodoro.setBreakLength(next)
                                onShowToast(
                                    if (next == 0) "Breaks turned off" else "Break set to ${next / 60}m"
                                )
                            },
                        )
                    }
                }
            }

            // Group 3: About
            item(key = "about_group") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsInfoRow(
                            title = "Version",
                            value = appVersion,
                        )
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        SettingsInfoRow(
                            title = "Storage",
                            value = "Local-first on device",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsBadgeIcon(
    icon: ImageVector,
    tint: Color,
    containerColor: Color,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsBadgeIcon(
            icon = icon,
            tint = MaterialTheme.colorScheme.primary,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsInfoRow(
    title: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        shape = RoundedCornerShape(8.dp),
        color = bg,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
        )
    }
}

private fun areAppNotificationsEnabled(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    return nm?.areNotificationsEnabled() ?: true
}
