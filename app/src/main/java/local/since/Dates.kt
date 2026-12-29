package local.since

import java.text.Collator
import java.text.Normalizer
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.UUID

val limits = mapOf("days" to 3650, "weeks" to 520, "months" to 120)

fun uuid(): String = UUID.randomUUID().toString()
fun now(): Long = System.currentTimeMillis()
fun Long.local(zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime = Instant.ofEpochMilli(this).atZone(zone)
fun Long.day(zone: ZoneId = ZoneId.systemDefault()): LocalDate = local(zone).toLocalDate()
fun LocalDate.pretty(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
fun stamp(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    ms.local(zone).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM))
fun stampTime(ms: Long, is24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault()): String =
    ms.local(zone).toLocalTime().format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a"))
fun formatTime(time: LocalTime, is24Hour: Boolean): String =
    time.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a"))
fun normalized(s: String): String = Normalizer.normalize(s.trim(), Normalizer.Form.NFKC).lowercase()

/**
 * Counts user-perceived grapheme clusters.
 * Uses Android ICU on device when available, falling back to java.text.BreakIterator in JVM unit tests.
 */
fun characters(s: String): Int {
    if (s.isEmpty()) return 0
    return try {
        val iterator = android.icu.text.BreakIterator.getCharacterInstance()
        iterator.setText(s)
        var n = 0
        while (iterator.next() != android.icu.text.BreakIterator.DONE) n++
        n
    } catch (_: Throwable) {
        val iterator = java.text.BreakIterator.getCharacterInstance()
        iterator.setText(s)
        var n = 0
        while (iterator.next() != java.text.BreakIterator.DONE) n++
        n
    }
}

data class Tracker(
    val id: String = uuid(),
    val name: String = "",
    val created: Long = now(),
    val updated: Long = created,
    val pin: Boolean = false,
    val archived: Boolean = false,
    val archivedAt: Long? = null,
    val rev: Long = 0,
    val every: Int = 0,
    val unit: String = "days",
    val first: LocalDate? = null,
    val notifyMe: Boolean = false,
    val alertsPaused: Boolean = false,
    val time: LocalTime = LocalTime.of(9, 0),
    val token: String = uuid(),
    val delivered: Boolean = false,
    val snooze: Long = 0,
    val quick: Long = -1,
    val boot: Int = -1
) {
    fun due(last: Long?, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        if (every <= 0) return null
        val date = last?.local(zone)?.toLocalDate() ?: return first
        return when (unit) {
            "months" -> date.plusMonths(every.toLong())
            "weeks" -> date.plusWeeks(every.toLong())
            else -> date.plusDays(every.toLong())
        }
    }

    fun reset(): Tracker = copy(delivered = false, snooze = 0, token = uuid())

    fun effectiveReminderActive(): Boolean = notifyMe && !alertsPaused && !archived && every > 0
}

data class Entry(
    val owner: String,
    val at: Long,
    val note: String = "",
    val id: String = uuid(),
    val zone: String = ZoneId.systemDefault().id,
    val offset: Int = at.local(ZoneId.of(zone)).offset.totalSeconds,
    val rev: Long = 0,
    val createdAt: Long = now(),
    val updatedAt: Long = createdAt,
    val source: String = "manual"
)

data class Row(val a: Tracker, val last: Long?, val count: Int) {
    val due: LocalDate? get() = a.due(last)

    fun dueIn(zone: ZoneId): LocalDate? = a.due(last, zone)

    /**
     * Mutually exclusive Home groups per PRD H01:
     * 0 = Overdue, 1 = Today, 2 = Upcoming, 3 = Tracking, 4 = No entries
     */
    fun group(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        dueIn(zone)?.let { it.compareTo(today).coerceIn(-1, 1) + 1 } ?: if (last == null) 4 else 3

    fun status(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = dueIn(zone) ?: return if (a.every > 0) "Starts after your first log" else ""
        val n = ChronoUnit.DAYS.between(today, d)
        return when {
            n < 0 -> "Overdue by " + quantity(-n, "day")
            n == 0L -> "Due today"
            n == 1L -> "Due tomorrow"
            else -> "Due " + d.pretty()
        }
    }
}

/**
 * Real, derived completion-gap metrics calculated strictly from actual logged entries.
 * Never fabricates values — returns null when fewer than 2 entries exist.
 */
data class IntervalStats(
    val gapsDays: List<Long>,
    val averageDays: Double,
    val minDays: Long,
    val maxDays: Long,
    val targetDays: Int?
)

fun targetIntervalDays(every: Int, unit: String): Int? {
    if (every <= 0) return null
    return when (unit) {
        "weeks" -> every * 7
        "months" -> every * 30
        else -> every
    }
}

fun computeIntervalStats(
    entries: List<Entry>,
    targetDays: Int? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    maxGaps: Int = 12
): IntervalStats? {
    if (entries.size < 2) return null
    val ordered = entries.sortedBy { it.at }
    val allGaps = mutableListOf<Long>()
    for (i in 1 until ordered.size) {
        val d1 = ordered[i - 1].at.day(zone)
        val d2 = ordered[i].at.day(zone)
        val diff = ChronoUnit.DAYS.between(d1, d2)
        if (diff >= 0L) allGaps.add(diff)
    }
    if (allGaps.isEmpty()) return null
    val recent = if (allGaps.size > maxGaps) allGaps.takeLast(maxGaps) else allGaps
    return IntervalStats(
        gapsDays = recent,
        averageDays = recent.average(),
        minDays = recent.minOrNull() ?: 0L,
        maxDays = recent.maxOrNull() ?: 0L,
        targetDays = targetDays
    )
}

fun quantity(n: Long, unit: String): String = "$n $unit" + if (n == 1L) "" else "s"

fun intervalLabel(every: Int, unit: String): String {
    val singular = when (unit) {
        "weeks" -> "week"
        "months" -> "month"
        else -> "day"
    }
    return quantity(every.toLong(), singular)
}

fun elapsed(last: Long?, clock: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    last ?: return "Never logged"
    val ms = clock - last
    val days = ChronoUnit.DAYS.between(last.day(zone), clock.day(zone))
    return when {
        ms < 0 -> stamp(last, zone) + " · Check device time"
        ms < 60_000 -> "Just now"
        days == 1L -> "Yesterday"
        days > 1 -> "$days days ago" + if (days >= 30) " · " + last.day(zone).pretty() else ""
        ms < 3_600_000 -> quantity(ms / 60_000, "minute") + " ago"
        else -> quantity(ms / 3_600_000, "hour") + " ago"
    }
}

/**
 * Structured elapsed readout for the two-column horological row layout.
 * [spoken] always retains the full natural-language PRD phrase for TalkBack and fallback layouts.
 */
data class ElapsedParts(
    val hero: String,
    val unit: String,
    val extraDate: String?,
    val spoken: String,
    val isFuture: Boolean = false,
    val isEmpty: Boolean = false
)

fun elapsedParts(last: Long?, clock: Long, zone: ZoneId = ZoneId.systemDefault()): ElapsedParts {
    val spoken = elapsed(last, clock, zone)
    if (last == null) {
        return ElapsedParts(hero = "—", unit = "NO LOG", extraDate = null, spoken = spoken, isEmpty = true)
    }
    val ms = clock - last
    val days = ChronoUnit.DAYS.between(last.day(zone), clock.day(zone))
    return when {
        ms < 0 -> ElapsedParts(hero = "!", unit = "CLOCK", extraDate = stamp(last, zone), spoken = spoken, isFuture = true)
        ms < 60_000 -> ElapsedParts(hero = "NOW", unit = "JUST", extraDate = null, spoken = spoken)
        days == 1L -> ElapsedParts(hero = "1", unit = "YDAY", extraDate = null, spoken = spoken)
        days > 1 -> ElapsedParts(
            hero = days.toString(),
            unit = "DAYS",
            extraDate = if (days >= 30) last.day(zone).pretty() else null,
            spoken = spoken
        )
        ms < 3_600_000 -> {
            val m = ms / 60_000
            ElapsedParts(hero = m.toString(), unit = if (m == 1L) "MIN" else "MINS", extraDate = null, spoken = spoken)
        }
        else -> {
            val h = ms / 3_600_000
            ElapsedParts(hero = h.toString(), unit = if (h == 1L) "HR" else "HRS", extraDate = null, spoken = spoken)
        }
    }
}

/**
 * Resolves a local reminder date/time in a timezone per PRD 04 DST contract:
 * - Gap (nonexistent local time): first valid instant after the gap.
 * - Overlap (repeated local time): earlier occurrence once.
 */
fun reminderAt(date: LocalDate, time: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Long {
    val local = date.atTime(time)
    val change = zone.rules.getTransition(local)
    return (if (change?.isGap == true) change.instant else local.atZone(zone).toInstant()).toEpochMilli()
}

/**
 * Computes milliseconds until the next visible display change on the shared foreground clock.
 * Avoids unconditional per-second polling when no visible entry needs second-level refresh.
 */
fun nextClockTickDelayMs(rows: List<Row>, clock: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val today = clock.day(zone)
    val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    var delay = (nextMidnight - clock).coerceAtLeast(1_000L)

    for (row in rows) {
        val last = row.last
        if (last != null) {
            val age = clock - last
            if (age in 0L until 60_000L) {
                val untilMinute = (60_000L - age).coerceAtLeast(250L)
                delay = minOf(delay, untilMinute)
            } else if (age >= 60_000L && last.day(zone) == today) {
                val remainder = if (age < 3_600_000L) 60_000L - (age % 60_000L)
                else 3_600_000L - (age % 3_600_000L)
                delay = minOf(delay, remainder.coerceAtLeast(500L))
            } else if (age < 0L) {
                delay = minOf(delay, (-age).coerceIn(1_000L, 60_000L))
            }
        }
        if (row.a.snooze > clock) {
            delay = minOf(delay, (row.a.snooze - clock).coerceAtLeast(1_000L))
        }
    }
    return delay.coerceAtLeast(500L)
}

fun homeGroups(
    rows: List<Row>,
    today: LocalDate,
    filter: Int,
    query: String,
    zone: ZoneId = ZoneId.systemDefault(),
    collator: Collator = Collator.getInstance()
): Map<Int, List<Row>> {
    val needle = normalized(query)
    return rows
        .filter {
            (needle.isEmpty() || normalized(it.a.name).contains(needle)) && when (filter) {
                1 -> it.group(today, zone) <= 1
                2 -> it.a.pin
                else -> true
            }
        }
        .groupBy { it.group(today, zone) }
        .toSortedMap()
        .mapValues { (g, items) ->
            items.sortedWith(
                compareByDescending<Row> { it.a.pin }
                    .thenBy {
                        when (g) {
                            1 -> it.a.time.toSecondOfDay().toLong()
                            3 -> -(it.last ?: 0L)
                            4 -> -it.a.created
                            else -> it.dueIn(zone)?.toEpochDay() ?: 0L
                        }
                    }
                    .thenComparator { l, r -> collator.compare(l.a.name, r.a.name) }
                    .thenBy { it.a.id }
            )
        }
}
