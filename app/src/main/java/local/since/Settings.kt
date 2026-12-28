package local.since

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun SettingsScreen(
    store: Store,
    ota: OtaUpdater,
    otaState: OtaState,
    rows: List<Row>,
    state: ScrollState,
    theme: String,
    setTheme: (String) -> Unit,
    allowed: Boolean,
    openArchive: () -> Unit,
    commit: Commit,
    notify: (String) -> Unit,
    onErased: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = store.prefs

    var hideNames by remember { mutableStateOf(prefs.getBoolean("private", false)) }
    var defaultTime by remember { mutableStateOf(prefs.getString("time", "09:00") ?: "09:00") }
    var lastExport by remember { mutableLongStateOf(prefs.getLong("lastExportAt", 0L)) }
    var includeBeta by remember { mutableStateOf(ota.includePrerelease) }
    var pendingRestore by remember { mutableStateOf<RestorePreview?>(null) }
    var eraseConfirm by remember { mutableStateOf(false) }
    var licensesDialog by remember { mutableStateOf(false) }
    var privacyDialog by remember { mutableStateOf(false) }
    var exportWarningDialog by remember { mutableStateOf(false) }

    val archivedCount = remember(rows) { rows.count { it.a.archived } }
    val requestedAlertsCount = remember(rows) { rows.count { !it.a.archived && it.a.notifyMe && it.a.every > 0 } }
    val pausedAlertsCount = remember(rows) { rows.count { !it.a.archived && it.a.notifyMe && it.a.alertsPaused } }

    // System document picker for export
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val json = withContext(Dispatchers.IO) {
                    encodeBackupJson(store.exportSnapshot())
                }
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("Could not open destination file.")
                    stream.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
                val ts = now()
                prefs.edit().putLong("lastExportAt", ts).apply()
                lastExport = ts
                notify("Export complete.")
            } catch (_: Exception) {
                notify("Export failed. File may be incomplete; previous export time kept.")
            }
        }
    }

    // System document picker for restore
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val preview = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error("Could not read selected file.")
                    val raw = stream.use { readBoundedUtf8(it) }
                    val bundle = decodeAndValidateBackup(raw)
                    buildRestorePreview(bundle, store.rows())
                }
                pendingRestore = preview
            } catch (e: IllegalArgumentException) {
                notify(e.message ?: "Backup file is invalid.")
            } catch (_: Exception) {
                notify("Couldn’t read backup file. Your existing data is unchanged.")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(state)
            .padding(bottom = 36.dp)
    ) {
        Column(pad.padding(top = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Heading("Settings")
            Meta("Stored on this device")
        }
        Hairline(horizontalPadding = false)

        // APPEARANCE
        SectionHeader("Appearance")
        Column(pad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val modes = listOf("System", "Light", "Dark")
            MinimalSegmentedBar(
                labels = modes,
                selectedIndex = modes.indexOf(theme).coerceAtLeast(0),
                onSelect = { setTheme(modes[it]) }
            )
            Meta("Follows your system text size and 12/24-hour clock format.")
        }

        Spacer(Modifier.height(6.dp))
        SectionHeader("Reminders")
        Column(pad) {
            val effectiveText = when {
                !allowed -> "Blocked by Android"
                pausedAlertsCount > 0 -> "$pausedAlertsCount paused after restore"
                requestedAlertsCount == 0 -> "No active reminders"
                else -> "$requestedAlertsCount active · enabled"
            }
            SettingsRow(
                title = "Notification status",
                subtitle = "$requestedAlertsCount requested · $effectiveText",
                icon = Icons.Outlined.Notifications,
                statusColor = when {
                    !allowed -> colors.error
                    pausedAlertsCount > 0 -> muted
                    requestedAlertsCount > 0 -> colors.primary
                    else -> null
                },
                onClick = {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    runCatching { context.startActivity(intent) }
                }
            )
            Hairline(horizontalPadding = false)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Default reminder time", style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
                    Meta("Initial time for new activities")
                }
                PickTime(defaultTime) { newTime ->
                    val valid = runCatching { LocalTime.parse(newTime).toString() }.getOrDefault("09:00")
                    defaultTime = valid
                    prefs.edit().putString("time", valid).apply()
                }
            }
            Hairline(horizontalPadding = false)
            Toggle(
                label = "Hide activity names",
                subtitle = "Show “An activity is due” on lock screen notifications",
                value = hideNames
            ) { checked ->
                hideNames = checked
                prefs.edit().putBoolean("private", checked).apply()
                scope.launch(Dispatchers.IO) { store.reconcile() }
            }
            Spacer(Modifier.height(6.dp))
            Meta("A trip across midnight can change the due date. Android may deliver reminders later.")
        }

        Spacer(Modifier.height(6.dp))
        SectionHeader("Data")
        Column(pad) {
            SettingsRow(
                title = "Export backup",
                subtitle = if (lastExport > 0L) "Last export: ${stamp(lastExport)}" else "No backup exported yet",
                icon = Icons.Outlined.FileUpload,
                onClick = { exportWarningDialog = true }
            )
            Hairline(horizontalPadding = false)
            SettingsRow(
                title = "Restore backup",
                subtitle = "Replace all data from a JSON export",
                icon = Icons.Outlined.FileDownload,
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
            )
            Hairline(horizontalPadding = false)
            SettingsRow(
                title = "Archived activities",
                subtitle = if (archivedCount == 0) "None archived" else if (archivedCount == 1) "1 archived activity" else "$archivedCount archived activities",
                icon = Icons.Outlined.Archive,
                onClick = openArchive
            )
            Hairline(horizontalPadding = false)
            SettingsRow(
                title = "Erase all data",
                subtitle = "Clears local history, settings, and pending reminders",
                icon = Icons.Outlined.DeleteOutline,
                destructive = true,
                onClick = { eraseConfirm = true }
            )
            Spacer(Modifier.height(8.dp))
            Meta("Your history stays on this device. Export a copy before uninstalling.")
        }

        Spacer(Modifier.height(6.dp))
        SectionHeader("Updates")
        Column(pad) {
            val updateSubtitle = when (otaState.status) {
                OtaStatus.CHECKING -> "Checking GitHub Releases…"
                OtaStatus.UPDATE_AVAILABLE -> "v${otaState.release?.version} available"
                OtaStatus.DOWNLOADING -> "Downloading (${otaState.progress.percent}%)"
                OtaStatus.VERIFYING -> "Verifying integrity…"
                OtaStatus.PERMISSION_REQUIRED -> "Install permission needed"
                OtaStatus.READY_TO_INSTALL -> "Ready to install"
                OtaStatus.ERROR -> "Last update check failed · Tap to retry"
                OtaStatus.UP_TO_DATE -> "Up to date · v${BuildConfig.VERSION_NAME}"
                else -> if (otaState.lastCheckedAt > 0L) {
                    "Current v${BuildConfig.VERSION_NAME} · Checked ${stamp(otaState.lastCheckedAt)}"
                } else {
                    "Current v${BuildConfig.VERSION_NAME} · Check GitHub Releases"
                }
            }
            SettingsRow(
                title = "Check for updates",
                subtitle = updateSubtitle,
                icon = Icons.Outlined.SystemUpdate,
                statusColor = when (otaState.status) {
                    OtaStatus.UPDATE_AVAILABLE, OtaStatus.READY_TO_INSTALL -> colors.primary
                    OtaStatus.PERMISSION_REQUIRED, OtaStatus.ERROR -> colors.error
                    else -> null
                },
                onClick = { ota.checkForUpdates(manual = true) }
            )
            Hairline(horizontalPadding = false)
            Toggle(
                label = "Include beta releases",
                subtitle = "Opt in to pre-release builds on GitHub",
                value = includeBeta
            ) { checked ->
                includeBeta = checked
                ota.includePrerelease = checked
            }
        }

        Spacer(Modifier.height(6.dp))
        SectionHeader("About")
        Column(pad) {
            SettingsRow(
                title = "Version",
                subtitle = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                icon = Icons.Outlined.Info
            )
            Hairline(horizontalPadding = false)
            SettingsRow(
                title = "Privacy summary",
                subtitle = "Local-only history · Network used solely for update checks",
                icon = Icons.Outlined.Lock,
                onClick = { privacyDialog = true }
            )
            Hairline(horizontalPadding = false)
            SettingsRow(
                title = "Open source licenses",
                subtitle = "Kotlin, Jetpack Compose, AndroidX",
                icon = Icons.Outlined.Description,
                onClick = { licensesDialog = true }
            )
            Hairline(horizontalPadding = false)
            SettingsRow(
                title = "Support",
                subtitle = "No activity data is ever included in support messages",
                icon = Icons.AutoMirrored.Outlined.HelpOutline
            )
        }
    }

    if (exportWarningDialog) {
        Confirm(
            title = "Export readable JSON?",
            body = "This backup file is human-readable. If you save it to cloud storage, that service may sync it.",
            action = "Choose location",
            cancel = { exportWarningDialog = false }
        ) {
            exportWarningDialog = false
            exportLauncher.launch("since-backup-${LocalDate.now()}.json")
        }
    }

    pendingRestore?.let { preview ->
        val dateRange = when {
            preview.minDate != null && preview.maxDate != null ->
                "${preview.minDate.pretty()} – ${preview.maxDate.pretty()}"
            else -> "No completions"
        }
        val body = buildString {
            append("Current: ${preview.currentActivities} activities · ${preview.currentEntries} entries (${preview.currentArchived} archived)\n\n")
            append("Backup: ${preview.incomingActivities} activities · ${preview.incomingEntries} entries (${preview.incomingArchived} archived)\n")
            append("Range: $dateRange\n")
            if (preview.incomingPausedAlerts > 0) {
                append("\n${preview.incomingPausedAlerts} reminder(s) will start paused so you can review and enable them.")
            }
            if (preview.incomingFutureEntries > 0) {
                append("\nWarning: ${preview.incomingFutureEntries} entry timestamp(s) are in the future. They will be flagged for review.")
            }
            append("\n\nAppearance preferences stay unchanged.")
        }
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = if (extraColors.isDark) extraColors.elevated else colors.background,
            shape = RoundedCornerShape(18.dp),
            title = { Text("Replace local data?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = muted)
                    TextButton(onClick = {
                        exportLauncher.launch("since-backup-${LocalDate.now()}.json")
                    }) {
                        Text("Export current data first", color = colors.primary)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chosen = preview.bundle
                    pendingRestore = null
                    commit(
                        "",
                        {
                            store.replaceAll(chosen)
                            store.cancelAllAlerts()
                        },
                        {
                            notify(
                                "Restored ${chosen.activities.size} activities and ${chosen.entries.size} entries." +
                                    if (preview.incomingPausedAlerts > 0) " Reminders are paused until reviewed." else ""
                            )
                        }
                    )
                }) {
                    Text("Replace my data", color = colors.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("Cancel", color = muted)
                }
            }
        )
    }

    if (eraseConfirm) {
        Confirm(
            title = "Erase all data?",
            body = "This removes all activities, history, settings, and pending reminders from this device. External backups you exported remain under your control.",
            action = "Erase all",
            destructive = true,
            cancel = { eraseConfirm = false }
        ) {
            eraseConfirm = false
            commit(
                "",
                {
                    store.eraseAll()
                    store.cancelAllAlerts()
                },
                {
                    hideNames = false
                    defaultTime = "09:00"
                    lastExport = 0L
                    onErased()
                }
            )
        }
    }

    if (privacyDialog) {
        AlertDialog(
            onDismissRequest = { privacyDialog = false },
            containerColor = if (extraColors.isDark) extraColors.elevated else colors.background,
            shape = RoundedCornerShape(18.dp),
            title = { Text("Privacy summary", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Since stores all activities and completions in private on-device storage.\n\n" +
                        "• Network access is used only to check GitHub Releases for app updates (with ETag caching)\n" +
                        "• No analytics SDK or telemetry\n" +
                        "• No ads, accounts, or tracking\n" +
                        "• Excluded from automatic cloud backup\n" +
                        "• Optional notifications stay on device",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted
                )
            },
            confirmButton = {
                TextButton(onClick = { privacyDialog = false }) {
                    Text("Done", color = colors.primary)
                }
            }
        )
    }

    if (licensesDialog) {
        AlertDialog(
            onDismissRequest = { licensesDialog = false },
            containerColor = if (extraColors.isDark) extraColors.elevated else colors.background,
            shape = RoundedCornerShape(18.dp),
            title = { Text("Open source licenses", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Since is built with:\n\n" +
                        "• Kotlin Standard Library (Apache 2.0)\n" +
                        "• Jetpack Compose & Material 3 (Apache 2.0)\n" +
                        "• AndroidX Activity & WorkManager (Apache 2.0)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted
                )
            },
            confirmButton = {
                TextButton(onClick = { licensesDialog = false }) {
                    Text("Close", color = colors.primary)
                }
            }
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    destructive: Boolean = false,
    statusColor: androidx.compose.ui.graphics.Color? = null,
    onClick: (() -> Unit)? = null
) {
    val modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 60.dp)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(vertical = 10.dp)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) colors.error else muted,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (destructive) colors.error else colors.onSurface,
                    fontSize = 15.sp
                )
                if (statusColor != null) {
                    Box(
                        modifier = Modifier
                            .size(5.5.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(statusColor)
                    )
                }
            }
            Meta(subtitle)
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = extraColors.divider,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
