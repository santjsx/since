package local.since

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TimelineEntryLine(
    e: Entry,
    title: String,
    isLatest: Boolean,
    showLineAbove: Boolean,
    showLineBelow: Boolean,
    isArchived: Boolean = false,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val diffZone = e.zone != ZoneId.systemDefault().id
    val railColor = extraColors.divider
    val dotColor = colors.primary
    val bgColor = colors.background

    // Draw the vertical timeline axis directly via drawBehind to eliminate IntrinsicSize.Min
    // double-measure passes inside LazyColumn (keeps scrolling locked at 60–120 FPS).
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Edit entry", onClick = onClick)
            .drawBehind {
                val cx = SinceSpace.outer.toPx() + 7.dp.toPx()
                val cy = 22.dp.toPx()
                val lineW = 1.dp.toPx()
                if (showLineAbove) {
                    drawLine(railColor, Offset(cx, 0f), Offset(cx, cy - 5.dp.toPx()), strokeWidth = lineW)
                }
                if (showLineBelow) {
                    drawLine(railColor, Offset(cx, cy + 5.dp.toPx()), Offset(cx, size.height), strokeWidth = lineW)
                }
                if (isLatest) {
                    drawCircle(dotColor, radius = 3.6.dp.toPx(), center = Offset(cx, cy))
                } else {
                    drawCircle(bgColor, radius = 3.3.dp.toPx(), center = Offset(cx, cy))
                    drawCircle(railColor, radius = 3.3.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.4.dp.toPx()))
                }
            }
            .padding(start = SinceSpace.outer + 26.dp, end = SinceSpace.outer),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when {
                            title.isNotEmpty() && isArchived -> "$title · Archived"
                            title.isNotEmpty() -> title
                            else -> stamp(e.at)
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (title.isNotEmpty()) 15.5.sp else 14.5.sp,
                            fontWeight = if (isLatest) FontWeight.SemiBold else FontWeight.Normal,
                            letterSpacing = (-0.15).sp
                        ),
                        color = colors.onSurface
                    )
                }
                if (title.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stampTime(e.at, is24Hour),
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted
                    )
                }
            }
            if (diffZone) {
                val origLocal = Instant.ofEpochMilli(e.at)
                    .atOffset(ZoneOffset.ofTotalSeconds(e.offset))
                    .toLocalDateTime()
                    .toString()
                    .replace('T', ' ')
                Meta("Captured $origLocal (${e.zone})")
            }
            if (e.note.isNotEmpty()) {
                Text(
                    text = e.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                    maxLines = 2
                )
            }
        }
    }
}

/**
 * Open-canvas Activity Detail view (D01) with proportional CadenceRule and ledger spec rows.
 */
@Composable
fun DetailScreen(
    row: Row,
    entries: List<Entry>,
    clock: Long,
    allowed: Boolean,
    store: Store,
    back: () -> Unit,
    commit: Commit,
    log: () -> Unit,
    go: (String) -> Unit
) {
    val a = row.a
    var archiveConfirm by remember { mutableStateOf(false) }
    val today = clock.day()
    val isOverdue = row.group(today) == 0
    val isFuture = row.last != null && row.last > clock

    Header("Activity", back) {
        Symbol(
            image = Icons.Outlined.PushPin,
            label = if (a.pin) "Unpin" else "Pin",
            tint = if (a.pin) colors.primary else colors.onSurface,
            onClick = {
                commit(
                    if (a.pin) "Unpinned" else "Pinned",
                    { store.save(a.copy(pin = !a.pin), false, null) },
                    {}
                )
            }
        )
        Symbol(Icons.Outlined.Edit, "Edit activity", onClick = { go("edit") })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        Column(
            modifier = pad.padding(top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (a.pin) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Pinned",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                }
            }
            Text(
                text = a.name,
                style = MaterialTheme.typography.titleLarge,
                color = muted
            )
            Text(
                text = elapsed(row.last, clock),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = if (isFuture) 24.sp else 36.sp,
                    lineHeight = if (isFuture) 30.sp else 40.sp,
                    letterSpacing = if (isFuture) (-0.4).sp else (-1.3).sp
                ),
                color = if (isOverdue || isFuture) colors.error else colors.onSurface
            )
            if (row.last != null) {
                Meta("Last logged ${stamp(row.last)}")
            } else {
                Meta("Use Log earlier to record a past completion.")
            }
        }

        // Proportional hairline cadence horizon bar (only when both last log & due date exist)
        val lastDate = row.last?.day()
        val dueDate = row.due
        if (lastDate != null && dueDate != null && a.every > 0 && !isFuture) {
            Spacer(Modifier.height(26.dp))
            CadenceRule(
                lastDate = lastDate,
                dueDate = dueDate,
                today = today,
                modifier = pad
            )
        }

        // Primary action pair on clean canvas
        Row(
            modifier = pad.padding(top = 26.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.weight(1.2f)) {
                PrimaryButton("Log now", onClick = log)
            }
            Box(Modifier.weight(1f)) {
                QuietButton("Log earlier") { go("earlier") }
            }
        }

        // Borderless ledger specification rows
        if (a.every > 0) {
            Spacer(Modifier.height(26.dp))
            Hairline()
            Column(pad.fillMaxWidth()) {
                SpecRow("Repeat", "Every ${intervalLabel(a.every, a.unit)}")
                Hairline(horizontalPadding = false)
                SpecRow(
                    label = "Next due",
                    value = row.due?.let { "${it.pretty()} · ${row.status(today)}" } ?: row.status(today),
                    valueColor = when {
                        isOverdue -> colors.error
                        row.group(today) == 1 -> colors.primary
                        else -> colors.onSurface
                    }
                )
                a.first?.let { initial ->
                    Hairline(horizontalPadding = false)
                    SpecRow("Initial date", initial.pretty())
                }
                Hairline(horizontalPadding = false)
                SpecRow(
                    label = "Reminders",
                    value = when {
                        !a.notifyMe -> "Off"
                        a.alertsPaused -> "Paused after restore"
                        !allowed -> "Blocked by Android"
                        isFuture -> "Suppressed · Check device time"
                        a.snooze > clock -> "Snoozed until ${stamp(a.snooze)}"
                        a.delivered -> "Delivered"
                        else -> "Requested · ${a.time}"
                    },
                    valueColor = if (a.notifyMe && (!allowed || isFuture)) colors.error else muted
                )
                if (a.alertsPaused && a.notifyMe) {
                    Spacer(Modifier.height(10.dp))
                    QuietButton("Enable reminders for this activity") {
                        commit(
                            "Reminders enabled",
                            { store.save(a.copy(alertsPaused = false), false, null) },
                            {}
                        )
                    }
                }
            }
            Hairline()
        }

        // Real-data cadence rhythm strip (only shown when >= 2 actual entries exist)
        val intervalStats = remember(entries, a.every, a.unit) {
            computeIntervalStats(entries, targetIntervalDays(a.every, a.unit))
        }
        if (intervalStats != null) {
            Spacer(Modifier.height(24.dp))
            IntervalRhythmStrip(
                stats = intervalStats,
                modifier = pad
            )
            Spacer(Modifier.height(8.dp))
            if (a.every == 0) Hairline()
        }

        // Recent entries timeline
        SectionHeader("Recent entries", count = if (row.count > 0) row.count else null)
        val recent = entries.take(5)
        if (recent.isEmpty()) {
            Column(pad.padding(vertical = 12.dp)) {
                Meta("Never logged. Tap Log now or add an earlier date with notes.")
            }
        } else {
            recent.forEachIndexed { index, e ->
                TimelineEntryLine(
                    e = e,
                    title = "",
                    isLatest = index == 0,
                    showLineAbove = index > 0,
                    showLineBelow = index < recent.lastIndex,
                    onClick = { go(e.id) }
                )
                if (index < recent.lastIndex) {
                    Box(Modifier.padding(start = 46.dp, end = SinceSpace.outer)) {
                        Hairline(horizontalPadding = false)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Hairline()
        Row(
            modifier = pad
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { go("history") }) {
                Text("View all history (${row.count})", color = colors.onSurface)
            }
            TextButton(onClick = { archiveConfirm = true }) {
                Text("Archive", color = muted)
            }
        }
    }

    if (archiveConfirm) {
        Confirm(
            title = "Archive ${a.name}?",
            body = "History stays available. Reminders stop until you restore this activity.",
            action = "Archive",
            cancel = { archiveConfirm = false }
        ) {
            archiveConfirm = false
            commit("Archived", { store.save(a.copy(archived = true), false, null) }, back)
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String, valueColor: Color = colors.onSurface) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = muted)
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * Archival Day Ledger History Screen (T01).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    rows: List<Row>,
    entries: List<Entry>,
    state: LazyListState,
    owner: String,
    from: String,
    to: String,
    limit: Int,
    change: (String, String, String) -> Unit,
    more: () -> Unit,
    open: (String) -> Unit
) {
    val rowMap = remember(rows) { rows.associateBy { it.a.id } }
    val collator = remember { java.text.Collator.getInstance() }
    val sortedRows = remember(rowMap, collator) {
        rowMap.values.sortedWith(compareBy<Row, String>(collator) { it.a.name }.thenBy { it.a.id })
    }
    val grouped = remember(entries, limit) {
        entries.take(limit).groupBy { it.at.day() }
    }
    val weekdayFmt = remember { DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()) }
    var menu by remember { mutableStateOf(false) }

    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item("header") {
            Column(pad.padding(top = 14.dp, bottom = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Heading("History")
                    Text(
                        text = when {
                            entries.isEmpty() -> "No entries"
                            entries.size > limit -> "$limit of $limit+ shown"
                            entries.size == 1 -> "1 entry"
                            else -> "${entries.size} entries"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box {
                        Row(
                            modifier = Modifier
                                .heightIn(min = SinceSpace.minTouch)
                                .clip(RoundedCornerShape(SinceSpace.controlRadius))
                                .background(extraColors.elevated)
                                .clickable { menu = true }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rowMap[owner]?.a?.name ?: "All activities",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Outlined.ArrowDropDown,
                                contentDescription = "Filter by activity",
                                tint = muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menu,
                            onDismissRequest = { menu = false },
                            containerColor = if (extraColors.isDark) extraColors.elevated else colors.background
                        ) {
                            DropdownMenuItem(
                                text = { Text("All activities") },
                                onClick = {
                                    menu = false
                                    change("", from, to)
                                }
                            )
                            sortedRows.forEach { r ->
                                val label = r.a.name + if (r.a.archived) " · Archived" else ""
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        menu = false
                                        change(r.a.id, from, to)
                                    }
                                )
                            }
                        }
                    }
                    PickDate(from, "From") { change(owner, it, to) }
                    PickDate(to, "To") { change(owner, from, it) }
                    if (from.isNotEmpty() || to.isNotEmpty() || owner.isNotEmpty()) {
                        TextButton(onClick = { change("", "", "") }) {
                            Text("Clear", color = colors.primary)
                        }
                    }
                }
            }
            Hairline(horizontalPadding = false)
        }

        if (entries.isEmpty()) {
            item("empty") {
                Column(pad.padding(top = 48.dp)) {
                    val invalidRange = to.isNotEmpty() && from.isNotEmpty() && from > to
                    Text(
                        text = if (invalidRange) "Invalid date range" else "No entries yet",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Meta(
                        if (invalidRange) "End date must be on or after the start date."
                        else "Completed entries will appear here grouped by calendar day."
                    )
                }
            }
        } else {
            val firstDate = grouped.keys.firstOrNull()
            grouped.forEach { (date, dayItems) ->
                item("d$date") {
                    SectionHeader(
                        title = date.pretty(),
                        trailing = date.format(weekdayFmt)
                    )
                }
                dayItems.forEachIndexed { idx, e ->
                    item(key = e.id) {
                        val rowInfo = rowMap[e.owner]
                        TimelineEntryLine(
                            e = e,
                            title = rowInfo?.a?.name.orEmpty(),
                            isLatest = idx == 0 && date == firstDate,
                            showLineAbove = idx > 0,
                            showLineBelow = idx < dayItems.lastIndex,
                            isArchived = rowInfo?.a?.archived == true,
                            onClick = { open(e.id) }
                        )
                        if (idx < dayItems.lastIndex) {
                            Box(Modifier.padding(start = 46.dp, end = SinceSpace.outer)) {
                                Hairline(horizontalPadding = false)
                            }
                        } else {
                            Hairline()
                        }
                    }
                }
            }

            if (entries.size > limit) {
                item("more") {
                    Box(pad.padding(top = 20.dp)) {
                        QuietButton("Load 50 more", onClick = more)
                    }
                }
            }
        }
    }
}

@Composable
fun Archived(
    rows: List<Row>,
    clock: Long,
    store: Store,
    back: () -> Unit,
    commit: Commit
) {
    val today = clock.day()
    Header("Archived", back)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        if (rows.isEmpty()) {
            item("empty") {
                Column(pad.padding(top = 48.dp)) {
                    Meta("Nothing archived. Archived activities keep their full history without firing reminders.")
                }
            }
        }
        items(rows, key = { it.a.id }) { r ->
            val a = r.a
            var action by remember { mutableStateOf("") }
            Column(
                modifier = pad
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = a.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface
                )
                Meta("${if (r.count == 1) "1 entry" else "${r.count} entries"} · ${elapsed(r.last, clock)}")
                if (a.every > 0) {
                    Meta("If restored: ${r.status(today)}")
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { action = "Restore" }) {
                        Text("Restore", color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { action = "Delete" }) {
                        Text("Delete permanently", color = colors.error)
                    }
                }
            }
            Hairline()

            if (action.isNotEmpty()) {
                val restore = action == "Restore"
                val body = if (restore) {
                    "Current schedule: ${r.status(today)}" + (r.due?.let { " · ${it.pretty()}" } ?: "")
                } else {
                    "This permanently removes ${a.name} and ${if (r.count == 1) "1 entry" else "${r.count} entries"}. This can’t be undone."
                }
                Confirm(
                    title = "$action ${a.name}?",
                    body = body,
                    action = if (restore) "Restore" else "Delete",
                    destructive = !restore,
                    cancel = { action = "" }
                ) {
                    action = ""
                    commit(
                        if (restore) "Restored" else "Deleted",
                        {
                            if (restore) store.save(a.copy(archived = false), false, null)
                            else store.purge(a)
                        },
                        {}
                    )
                }
            }
        }
    }
}
