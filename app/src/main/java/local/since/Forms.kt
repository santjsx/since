package local.since

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
fun Guard(title: String, dirty: Boolean, back: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    fun exit() {
        if (dirty) confirm = true else back()
    }
    BackHandler { exit() }
    Header(title, ::exit)
    if (confirm) {
        Confirm(
            title = "Discard changes?",
            body = "Your edits haven’t been saved.",
            action = "Discard",
            destructive = true,
            cancel = { confirm = false },
            accept = back
        )
    }
}

@Composable
fun Toggle(label: String, value: Boolean, subtitle: String = "", change: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable { change(!value) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
            if (subtitle.isNotEmpty()) Meta(subtitle)
        }
        Spacer(Modifier.width(12.dp))
        SinceToggle(
            checked = value,
            onCheckedChange = change
        )
    }
}

@Composable
fun MinimalChips(labels: List<String>, selected: String, change: (String) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        labels.forEach { s ->
            val active = selected == s
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (active) colors.onSurface else colors.background,
                border = if (active) null else BorderStroke(SinceSpace.hairline, extraColors.divider),
                modifier = Modifier
                    .heightIn(min = SinceSpace.minTouch)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { change(s) }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = s.replaceFirstChar { it.uppercase() },
                        color = if (active) colors.background else colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun PickDate(value: String, empty: String, change: (String) -> Unit) {
    val c = LocalContext.current
    val date = value.date() ?: LocalDate.now()
    Row(
        modifier = Modifier
            .heightIn(min = SinceSpace.minTouch)
            .clip(RoundedCornerShape(10.dp))
            .border(SinceSpace.hairline, extraColors.divider, RoundedCornerShape(10.dp))
            .clickable {
                DatePickerDialog(
                    c,
                    { _, y, m, d -> change(LocalDate.of(y, m + 1, d).toString()) },
                    date.year,
                    date.monthValue - 1,
                    date.dayOfMonth
                ).show()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.CalendarToday, null, Modifier.size(16.dp), tint = muted)
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (value.isEmpty()) empty else date.pretty(),
            fontSize = 14.sp,
            color = if (value.isEmpty()) muted else colors.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun PickTime(value: String, change: (String) -> Unit) {
    val c = LocalContext.current
    val time = runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.of(9, 0))
    val full = DateFormat.is24HourFormat(c)
    Row(
        modifier = Modifier
            .heightIn(min = SinceSpace.minTouch)
            .clip(RoundedCornerShape(10.dp))
            .border(SinceSpace.hairline, extraColors.divider, RoundedCornerShape(10.dp))
            .clickable {
                TimePickerDialog(
                    c,
                    { _, h, m -> change(LocalTime.of(h, m).toString()) },
                    time.hour,
                    time.minute,
                    full
                ).show()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = muted)
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatTime(time, full),
            fontSize = 14.sp,
            color = colors.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MomentPicker(
    date: String,
    time: String,
    showYesterdayShortcut: Boolean = true,
    setDate: (String) -> Unit,
    setTime: (String) -> Unit
): Long? {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PickDate(date, "Date", setDate)
        PickTime(time, setTime)
        if (showYesterdayShortcut) {
            val yesterday = LocalDate.now().minusDays(1).toString()
            if (date != yesterday) {
                TextButton(
                    onClick = { setDate(yesterday) },
                    modifier = Modifier.heightIn(min = SinceSpace.minTouch)
                ) {
                    Text("Yesterday", color = colors.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }

    val local = runCatching { LocalDateTime.parse("${date}T$time") }.getOrNull() ?: return null
    val offsets = ZoneId.systemDefault().rules.getValidOffsets(local)
    var choice by rememberSaveable(date, time) { mutableIntStateOf(0) }

    if (offsets.isEmpty()) {
        Meta("This time doesn’t exist in your time zone. Choose another time.", colors.error)
        return null
    }
    if (offsets.size > 1) {
        Meta("This time occurs twice. Choose an offset.")
        val labels = offsets.map { it.toString() }
        MinimalChips(labels, labels[choice.coerceIn(labels.indices)]) {
            choice = labels.indexOf(it).coerceAtLeast(0)
        }
    }
    val ms = local.toInstant(offsets[choice.coerceIn(offsets.indices)]).toEpochMilli()
    if (ms > now()) {
        Meta("Choose a time in the past.", colors.error)
        return null
    }
    return ms
}

fun Long.minute(): String = local().toLocalTime().withNano(0).withSecond(0).toString()

/**
 * Cotton-Paper Focus Canvas for Add / Edit Activity (A01).
 */
@Composable
fun ActivityForm(
    row: Row?,
    seed: String,
    rows: List<Row>,
    store: Store,
    back: () -> Unit,
    open: (String) -> Unit,
    commit: Commit,
    saved: (Tracker) -> Unit
) {
    val raw by rememberSaveable {
        val defaultTime = runCatching {
            LocalTime.parse(store.prefs.getString("time", "09:00"))
        }.getOrDefault(LocalTime.of(9, 0))
        mutableStateOf((row?.a ?: Tracker(name = seed, time = defaultTime)).json().toString())
    }
    val a = remember(raw) { JSONObject(raw).tracker() }

    var name by rememberSaveable { mutableStateOf(a.name) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var day by rememberSaveable { mutableStateOf(now().day().toString()) }
    var time by rememberSaveable { mutableStateOf(now().minute()) }
    var repeat by rememberSaveable { mutableStateOf(a.every > 0) }
    var number by rememberSaveable { mutableStateOf(if (a.every == 0) "7" else a.every.toString()) }
    var unit by rememberSaveable { mutableStateOf(a.unit) }
    var first by rememberSaveable { mutableStateOf(a.first?.toString().orEmpty()) }
    var notify by rememberSaveable { mutableStateOf(a.notifyMe && !a.alertsPaused) }
    var preferred by rememberSaveable { mutableStateOf(a.time.toString()) }
    var permissionDeniedWarning by remember { mutableStateOf(false) }
    var duplicate by remember { mutableStateOf<Tracker?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionDeniedWarning = !granted
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val n = if (repeat) number.toIntOrNull() ?: 0 else 0
    val max = limits.getValue(unit)
    val validInterval = !repeat || n in 1..max
    val prefTime = runCatching { LocalTime.parse(preferred) }.getOrDefault(LocalTime.of(9, 0))
    val next = a.copy(
        name = name.trim(),
        every = n,
        unit = unit,
        first = if (repeat && (row != null || mode == 0)) first.date() else null,
        notifyMe = repeat && notify,
        alertsPaused = false,
        time = prefTime
    )

    val isDirty = next.name != a.name ||
        next.every != a.every ||
        next.unit != a.unit ||
        next.first != a.first ||
        next.notifyMe != (a.notifyMe && !a.alertsPaused) ||
        next.time != a.time ||
        mode != 0 ||
        repeat != (a.every > 0)

    Guard(if (row == null) "Add activity" else "Edit activity", isDirty, back)

    Column(
        modifier = pad
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 24.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        val size = characters(name.trim())
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Activity name",
                style = MaterialTheme.typography.labelMedium,
                color = muted
            )
            MinimalUnderlineField(
                value = name,
                onValueChange = { name = it },
                placeholder = "e.g. Change bedsheets",
                isError = size > 80,
                focusRequester = focus,
                supportingStart = if (size > 80) "Keep it under 80 characters" else "",
                supportingEnd = "$size / 80"
            )
        }

        var chosen: Long? = null
        if (row == null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "First entry",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted
                )
                MinimalSegmentedBar(
                    labels = listOf("No entry yet", "Done now", "Past date"),
                    selectedIndex = mode,
                    onSelect = { mode = it }
                )
                if (mode == 2) {
                    Spacer(Modifier.height(2.dp))
                    chosen = MomentPicker(day, time, setDate = { day = it }, setTime = { time = it })
                }
            }
        }

        Hairline(horizontalPadding = false)

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Toggle("Repeat after", repeat, "Optional cadence in days, weeks, or months") { repeat = it }
            if (repeat) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(92.dp)) {
                        MinimalUnderlineField(
                            value = number,
                            onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) number = it },
                            placeholder = "7",
                            isError = !validInterval,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            supportingStart = if (!validInterval) "1–$max" else ""
                        )
                    }
                    MinimalChips(limits.keys.toList(), unit) { unit = it }
                }

                val anchor = row?.last ?: if (mode == 1) now() else chosen
                if (anchor == null && mode == 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PickDate(first, "Optional first due date") { first = it }
                        if (first.isNotEmpty()) {
                            TextButton(onClick = { first = "" }) {
                                Text("Clear", color = muted)
                            }
                        }
                    }
                }

                if (validInterval) {
                    val previewText = next.due(anchor)?.let { "Next due · ${it.pretty()}" }
                        ?: "Starts after your first log"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(extraColors.accentWash)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                        )
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Hairline(horizontalPadding = false)

                Toggle("Notify me", notify, "Optional reminder on due day") { enabled ->
                    notify = enabled
                    if (enabled && !store.ctx.allowed()) {
                        if (Build.VERSION.SDK_INT >= 33) {
                            permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            permissionDeniedWarning = true
                        }
                    }
                }
                if (notify) {
                    PickTime(preferred) { preferred = it }
                    Meta("Android may deliver reminders later.")
                    if (permissionDeniedWarning || !store.ctx.allowed()) {
                        Meta(
                            "You can still save. Enable alerts in Settings → Notifications.",
                            colors.error
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        fun submit() {
            val at = if (row == null && mode == 1) now() else if (row == null) chosen else null
            commit("", { store.save(next, row == null, at) }, { saved(next) })
        }

        PrimaryButton(
            label = "Save activity",
            enabled = size in 1..80 && validInterval && (row != null || mode != 2 || chosen != null)
        ) {
            duplicate = rows.map { it.a }.find {
                !it.archived && it.id != a.id && normalized(it.name) == normalized(next.name)
            }
            if (duplicate == null) submit()
        }

        duplicate?.let { other ->
            AlertDialog(
                onDismissRequest = { duplicate = null },
                containerColor = if (extraColors.isDark) extraColors.elevated else colors.background,
                shape = RoundedCornerShape(16.dp),
                title = { Text("Activity already exists", style = MaterialTheme.typography.titleLarge) },
                text = { Text(other.name, style = MaterialTheme.typography.bodyMedium, color = muted) },
                confirmButton = {
                    TextButton(onClick = {
                        duplicate = null
                        submit()
                    }) {
                        Text(if (row == null) "Create anyway" else "Save anyway", color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        duplicate = null
                        open(other.id)
                    }) {
                        Text("Open existing", color = muted)
                    }
                }
            )
        }
    }
}

@Composable
fun EntryForm(
    store: Store,
    id: String,
    editing: Boolean,
    back: () -> Unit,
    commit: Commit,
    log: (Tracker, Entry?) -> Unit,
    openEntry: (String) -> Unit
) {
    var data by remember { mutableStateOf<Triple<Tracker, Entry?, List<Entry>>?>(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(id, editing) {
        failed = false
        data = null
        try {
            data = withContext(Dispatchers.IO) {
                val db = store.readableDatabase
                val e = if (editing) store.entryById(id) ?: error("Missing") else null
                val a = db.find(e?.owner ?: id) ?: error("Missing")
                Triple(a, e, store.history(a.id, limit = 2))
            }
        } catch (_: Exception) {
            failed = true
        }
    }

    if (failed) {
        Header("Entry unavailable", back)
        Column(pad.padding(top = 32.dp)) {
            Meta("This entry could not be found.")
        }
        return
    }

    val loaded = data
    if (loaded == null) {
        Header(if (editing) "Edit entry" else "Log earlier", back)
        Box(Modifier.fillMaxSize())
        return
    }
    val (a, e, latest) = loaded

    val initial = e?.at ?: now()
    var original by rememberSaveable(id, editing) { mutableLongStateOf(initial) }
    var revision by rememberSaveable(id, editing) { mutableLongStateOf(a.rev) }
    var day by rememberSaveable(id, editing) { mutableStateOf(initial.day().toString()) }
    var time by rememberSaveable(id, editing) { mutableStateOf(initial.minute()) }
    var note by rememberSaveable(id, editing) { mutableStateOf(e?.note.orEmpty()) }
    var changed by rememberSaveable(id, editing) { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf(false) }
    var collidingEntry by remember { mutableStateOf<Entry?>(null) }
    var bodyVisible by remember(id, editing) { mutableStateOf(false) }
    LaunchedEffect(id, editing) { bodyVisible = true }
    val bodyAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (bodyVisible) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(if (LocalAnimationsEnabled.current) SinceMotion.FEEDBACK_MS else 0, easing = SinceMotion.EaseOut),
        label = "entryBodyFade"
    )

    Guard(if (editing) "Edit entry" else "Log earlier", changed || note != e?.note.orEmpty(), back)

    Column(
        modifier = pad
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .graphicsLayer { alpha = bodyAlpha }
            .padding(top = 24.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (editing) "Recorded entry" else "Earlier entry",
                style = MaterialTheme.typography.labelMedium,
                color = muted
            )
            Heading(a.name)
            if (e != null) {
                Meta(stamp(e.at))
                if (e.zone != ZoneId.systemDefault().id) {
                    val orig = Instant.ofEpochMilli(e.at)
                        .atOffset(ZoneOffset.ofTotalSeconds(e.offset))
                        .toLocalDateTime()
                        .toString()
                        .replace('T', ' ')
                    Meta("Originally $orig · ${e.zone}")
                }
            }
        }

        val picked = MomentPicker(
            date = day,
            time = time,
            showYesterdayShortcut = true,
            setDate = {
                day = it
                changed = true
            },
            setTime = {
                time = it
                changed = true
            }
        )
        val ms = if (editing && !changed && original <= now()) original else picked

        LaunchedEffect(ms, a.id, e?.id) {
            collidingEntry = if (ms != null) {
                withContext(Dispatchers.IO) { store.findDuplicateEntry(a.id, ms, e?.id) }
            } else null
        }

        val other = latest.find { it.id != e?.id }?.at

        if (collidingEntry != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(extraColors.overdueWash)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "An entry already exists at this exact time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { collidingEntry?.let { openEntry(it.id) } }) {
                    Text("Edit existing", color = colors.error, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            if (ms != null && other != null && ms < other && !editing) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(extraColors.elevated)
                        .padding(14.dp)
                ) {
                    Meta("This adds history. Your next date stays the same.")
                }
            }
            if (a.every > 0 && ms != null) {
                val nextDue = a.due(maxOf(other ?: Long.MIN_VALUE, ms))
                if (nextDue != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(extraColors.accentWash)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                        )
                        Text(
                            text = "Next due · ${nextDue.pretty()}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        val noteSize = characters(note)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Note (optional)",
                style = MaterialTheme.typography.labelMedium,
                color = muted
            )
            MinimalUnderlineField(
                value = note,
                onValueChange = { note = it },
                placeholder = "Add details, brand, or context",
                isError = noteSize > 1000,
                singleLine = false,
                minLines = 3,
                supportingStart = if (noteSize > 1000) "Keep note under 1,000 characters" else "",
                supportingEnd = "$noteSize / 1000"
            )
        }

        val expected = a.copy(rev = revision)
        PrimaryButton(
            label = if (editing) "Save changes" else "Log entry",
            enabled = ms != null && noteSize <= 1000 && collidingEntry == null
        ) {
            if (ms != null) {
                if (e == null) {
                    log(expected, Entry(owner = a.id, at = ms, note = note, source = "manual"))
                } else {
                    val updated = if (ms == e.at) {
                        e.copy(note = note)
                    } else {
                        Entry(
                            owner = a.id,
                            at = ms,
                            note = note,
                            id = e.id,
                            rev = e.rev,
                            createdAt = e.createdAt,
                            source = e.source
                        )
                    }
                    commit("Entry saved", { store.correct(expected, updated, false) }, back)
                }
            }
        }

        if (e != null) {
            TextButton(onClick = { deleteConfirm = true }) {
                Text("Delete entry", color = colors.error)
            }
            if (deleteConfirm) {
                val nextAfterDelete = a.due(other)
                val body = buildString {
                    append("${a.name} · ${stamp(e.at)}\n")
                    append(
                        when {
                            a.every <= 0 -> "This activity has no repeat interval."
                            other == null && a.first != null ->
                                "Initial due date ${a.first.pretty()} will become active again."
                            nextAfterDelete != null ->
                                "Next due after deletion: ${nextAfterDelete.pretty()}"
                            else -> "Next due after deletion: Starts after your first log"
                        }
                    )
                }
                Confirm(
                    title = "Delete entry?",
                    body = body,
                    action = "Delete",
                    destructive = true,
                    cancel = { deleteConfirm = false }
                ) {
                    deleteConfirm = false
                    commit("Entry deleted", { store.correct(expected, e, true) }, back)
                }
            }
        }
    }
}
