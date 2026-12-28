package local.since

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

const val BACKUP_FORMAT_VERSION = 1
const val MAX_BACKUP_BYTES = 50L * 1024L * 1024L

data class BackupBundle(
    val formatVersion: Int,
    val exportedAt: Long,
    val activities: List<Tracker>,
    val entries: List<Entry>
)

data class RestorePreview(
    val bundle: BackupBundle,
    val currentActivities: Int,
    val currentEntries: Int,
    val currentArchived: Int,
    val incomingActivities: Int,
    val incomingEntries: Int,
    val incomingArchived: Int,
    val incomingFutureEntries: Int,
    val incomingPausedAlerts: Int,
    val minDate: LocalDate?,
    val maxDate: LocalDate?
)

/**
 * Serializes domain data only (excludes OS permissions, pending actions, delivery tokens, device settings).
 */
fun encodeBackupJson(bundle: BackupBundle): String {
    val root = JSONObject()
    root.put("formatVersion", bundle.formatVersion)
    root.put("exportedAt", bundle.exportedAt)

    val acts = JSONArray()
    for (a in bundle.activities) {
        acts.put(JSONObject().apply {
            put("id", a.id)
            put("displayName", a.name)
            put("createdAt", a.created)
            put("updatedAt", a.updated)
            put("pinned", a.pin)
            if (a.archivedAt != null) put("archivedAt", a.archivedAt)
            else if (a.archived) put("archivedAt", a.updated)
            else put("archivedAt", JSONObject.NULL)
            if (a.every > 0) {
                put("intervalValue", a.every)
                put("intervalUnit", a.unit)
            } else {
                put("intervalValue", JSONObject.NULL)
                put("intervalUnit", JSONObject.NULL)
            }
            if (a.first != null) put("firstDueLocalDate", a.first.toString())
            else put("firstDueLocalDate", JSONObject.NULL)
            put("notifyRequested", a.notifyMe)
            put("preferredLocalTime", a.time.toString())
        })
    }
    root.put("activities", acts)

    val entries = JSONArray()
    for (e in bundle.entries) {
        entries.put(JSONObject().apply {
            put("id", e.id)
            put("activityId", e.owner)
            put("occurredAt", e.at)
            put("originalZoneId", e.zone)
            put("originalOffsetSeconds", e.offset)
            put("createdAt", e.createdAt)
            put("updatedAt", e.updatedAt)
            if (e.note.isNotEmpty()) put("note", e.note) else put("note", JSONObject.NULL)
            put("source", e.source)
        })
    }
    root.put("completions", entries)
    return root.toString(2)
}

/**
 * Reads up to [MAX_BACKUP_BYTES] from [stream] without loading unbounded data into memory.
 */
fun readBoundedUtf8(stream: InputStream, maxBytes: Long = MAX_BACKUP_BYTES): String {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val read = stream.read(buf)
        if (read < 0) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException("Backup file exceeds the 50 MB safety limit.")
        }
        out.write(buf, 0, read)
    }
    return out.toString(Charsets.UTF_8.name())
}

private fun JSONObject.requireStrictString(key: String, label: String): String {
    if (!has(key) || isNull(key)) throw IllegalArgumentException("Missing $label.")
    val raw = opt(key)
    if (raw !is String) throw IllegalArgumentException("Invalid $label (expected text).")
    return raw
}

private fun JSONObject.optStrictString(key: String, fallback: String = ""): String {
    if (!has(key) || isNull(key)) return fallback
    val raw = opt(key)
    if (raw !is String) throw IllegalArgumentException("Invalid value for $key (expected text).")
    return raw
}

private fun JSONObject.requireStrictLong(key: String, label: String): Long {
    if (!has(key) || isNull(key)) throw IllegalArgumentException("Missing $label.")
    val raw = opt(key)
    return when (raw) {
        is Int -> raw.toLong()
        is Long -> raw
        else -> throw IllegalArgumentException("Invalid $label (expected whole number).")
    }
}

private fun JSONObject.optStrictLong(key: String, fallback: Long, label: String): Long {
    if (!has(key) || isNull(key)) return fallback
    val raw = opt(key)
    return when (raw) {
        is Int -> raw.toLong()
        is Long -> raw
        else -> throw IllegalArgumentException("Invalid $label (expected whole number).")
    }
}

private fun JSONObject.requireStrictInt(key: String, label: String): Int {
    if (!has(key) || isNull(key)) throw IllegalArgumentException("Missing $label.")
    val raw = opt(key)
    return when (raw) {
        is Int -> raw
        is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt()
        else throw IllegalArgumentException("Invalid $label (out of range).")
        else -> throw IllegalArgumentException("Invalid $label (expected whole number).")
    }
}

private fun JSONObject.optStrictBoolean(key: String, fallback: Boolean = false): Boolean {
    if (!has(key) || isNull(key)) return fallback
    val raw = opt(key)
    if (raw !is Boolean) throw IllegalArgumentException("Invalid value for $key (expected boolean).")
    return raw
}

/**
 * Strictly validates an imported backup JSON string. Never mutates history or executes imported content.
 */
fun decodeAndValidateBackup(json: String, currentNow: Long = now()): BackupBundle {
    if (json.isBlank()) throw IllegalArgumentException("Backup file is empty.")
    val root = try {
        JSONObject(json)
    } catch (_: Exception) {
        throw IllegalArgumentException("Backup file isn’t valid JSON.")
    }

    val version = root.requireStrictInt("formatVersion", "backup format version")
    if (version != BACKUP_FORMAT_VERSION) {
        throw IllegalArgumentException("Unsupported backup version ($version).")
    }

    val exportedAt = root.optStrictLong("exportedAt", currentNow, "export timestamp")
    if (exportedAt <= 0L) throw IllegalArgumentException("Invalid export timestamp.")

    val actsJson = root.optJSONArray("activities")
        ?: throw IllegalArgumentException("Backup is missing activities.")
    val compsJson = root.optJSONArray("completions")
        ?: throw IllegalArgumentException("Backup is missing completions.")

    val activities = mutableListOf<Tracker>()
    val activityIds = HashSet<String>()

    for (i in 0 until actsJson.length()) {
        val obj = actsJson.optJSONObject(i)
            ?: throw IllegalArgumentException("Invalid activity record at index $i.")
        val id = obj.requireStrictString("id", "activity ID at index $i").trim()
        if (id.isEmpty()) throw IllegalArgumentException("Activity at index $i has no ID.")
        if (!activityIds.add(id)) throw IllegalArgumentException("Duplicate activity ID found.")

        val displayName = obj.requireStrictString("displayName", "activity name").trim()
        val nameLen = characters(displayName)
        if (nameLen !in 1..80) {
            throw IllegalArgumentException("An activity name is invalid (must be 1–80 characters).")
        }

        val createdAt = obj.requireStrictLong("createdAt", "activity createdAt timestamp")
        if (createdAt < 0) throw IllegalArgumentException("Invalid activity createdAt timestamp.")
        val updatedAt = obj.optStrictLong("updatedAt", createdAt, "activity updatedAt timestamp")
        if (updatedAt < 0) throw IllegalArgumentException("Invalid activity updatedAt timestamp.")

        val pinned = obj.optStrictBoolean("pinned", false)
        val archivedAt: Long? = if (obj.has("archivedAt") && !obj.isNull("archivedAt")) {
            obj.requireStrictLong("archivedAt", "archivedAt timestamp").also {
                if (it < 0) throw IllegalArgumentException("Invalid archivedAt timestamp.")
            }
        } else null

        val hasVal = obj.has("intervalValue") && !obj.isNull("intervalValue")
        val hasUnit = obj.has("intervalUnit") && !obj.isNull("intervalUnit")
        if (hasVal != hasUnit) {
            throw IllegalArgumentException("Interval value and unit must both be set or empty.")
        }
        var every = 0
        var unit = "days"
        if (hasVal && hasUnit) {
            val rawUnit = obj.requireStrictString("intervalUnit", "interval unit")
            val max = limits[rawUnit]
                ?: throw IllegalArgumentException("Unknown interval unit: $rawUnit")
            val rawEvery = obj.requireStrictInt("intervalValue", "interval value")
            if (rawEvery !in 1..max) {
                throw IllegalArgumentException("Interval value $rawEvery out of range for $rawUnit.")
            }
            every = rawEvery
            unit = rawUnit
        }

        val firstDue: LocalDate? = if (obj.has("firstDueLocalDate") && !obj.isNull("firstDueLocalDate")) {
            try {
                LocalDate.parse(obj.requireStrictString("firstDueLocalDate", "first due date"))
            } catch (e: IllegalArgumentException) {
                throw if (e.message?.startsWith("Invalid first due date") == true) e
                else IllegalArgumentException("Invalid first due date in backup.")
            } catch (_: Exception) {
                throw IllegalArgumentException("Invalid first due date in backup.")
            }
        } else null

        val notifyRequested = obj.optStrictBoolean("notifyRequested", false)
        val prefTimeStr = obj.optStrictString("preferredLocalTime", "09:00")
        val preferredTime = try {
            LocalTime.parse(prefTimeStr)
        } catch (_: Exception) {
            throw IllegalArgumentException("Invalid preferred reminder time in backup.")
        }

        activities.add(
            Tracker(
                id = id,
                name = displayName,
                created = createdAt,
                updated = updatedAt,
                pin = pinned,
                archived = archivedAt != null,
                archivedAt = archivedAt,
                rev = 0,
                every = every,
                unit = unit,
                first = if (every > 0) firstDue else null,
                notifyMe = every > 0 && notifyRequested,
                alertsPaused = false,
                time = preferredTime
            )
        )
    }

    val entries = mutableListOf<Entry>()
    val entryIds = HashSet<String>()
    val ownerAtPairs = HashSet<Pair<String, Long>>()

    for (i in 0 until compsJson.length()) {
        val obj = compsJson.optJSONObject(i)
            ?: throw IllegalArgumentException("Invalid completion record at index $i.")
        val id = obj.requireStrictString("id", "completion ID at index $i").trim()
        if (id.isEmpty()) throw IllegalArgumentException("Completion at index $i has no ID.")
        if (!entryIds.add(id)) throw IllegalArgumentException("Duplicate completion ID found.")

        val activityId = obj.requireStrictString("activityId", "completion activityId").trim()
        if (activityId !in activityIds) {
            throw IllegalArgumentException("Backup contains an entry referencing a missing activity.")
        }

        val occurredAt = obj.requireStrictLong("occurredAt", "completion occurredAt timestamp")
        if (occurredAt < 0) throw IllegalArgumentException("Invalid completion timestamp.")

        if (!ownerAtPairs.add(activityId to occurredAt)) {
            throw IllegalArgumentException("Duplicate timestamp found for the same activity.")
        }

        val zoneStr = obj.optStrictString("originalZoneId", ZoneId.systemDefault().id)
        val parsedZone = try {
            ZoneId.of(zoneStr)
        } catch (_: Exception) {
            throw IllegalArgumentException("Invalid time zone in backup: $zoneStr")
        }

        val offsetSec = if (obj.has("originalOffsetSeconds") && !obj.isNull("originalOffsetSeconds")) {
            obj.requireStrictInt("originalOffsetSeconds", "UTC offset").also {
                try {
                    ZoneOffset.ofTotalSeconds(it)
                } catch (_: Exception) {
                    throw IllegalArgumentException("Invalid UTC offset in backup.")
                }
            }
        } else occurredAt.local(parsedZone).offset.totalSeconds

        val note = obj.optStrictString("note", "")
        if (characters(note) > 1000) {
            throw IllegalArgumentException("A completion note exceeds 1,000 characters.")
        }

        val createdAt = obj.optStrictLong("createdAt", occurredAt, "completion createdAt timestamp")
        if (createdAt < 0) throw IllegalArgumentException("Invalid completion createdAt timestamp.")
        val updatedAt = obj.optStrictLong("updatedAt", createdAt, "completion updatedAt timestamp")
        if (updatedAt < 0) throw IllegalArgumentException("Invalid completion updatedAt timestamp.")
        val source = obj.optStrictString("source", "import").ifBlank { "import" }
        if (characters(source) > 40) {
            throw IllegalArgumentException("Invalid completion source value in backup.")
        }

        entries.add(
            Entry(
                id = id,
                owner = activityId,
                at = occurredAt,
                note = note,
                zone = zoneStr,
                offset = offsetSec,
                rev = 0,
                createdAt = createdAt,
                updatedAt = updatedAt,
                source = source
            )
        )
    }

    return BackupBundle(
        formatVersion = version,
        exportedAt = exportedAt,
        activities = activities,
        entries = entries
    )
}

fun buildRestorePreview(
    bundle: BackupBundle,
    currentRows: List<Row>,
    currentNow: Long = now(),
    zone: ZoneId = ZoneId.systemDefault()
): RestorePreview {
    val dates = bundle.entries.map { it.at.day(zone) }
    return RestorePreview(
        bundle = bundle,
        currentActivities = currentRows.size,
        currentEntries = currentRows.sumOf { it.count },
        currentArchived = currentRows.count { it.a.archived },
        incomingActivities = bundle.activities.size,
        incomingEntries = bundle.entries.size,
        incomingArchived = bundle.activities.count { it.archived },
        incomingFutureEntries = bundle.entries.count { it.at > currentNow },
        incomingPausedAlerts = bundle.activities.count { it.notifyMe && it.every > 0 && !it.archived },
        minDate = dates.minOrNull(),
        maxDate = dates.maxOrNull()
    )
}
