package local.since

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

fun Tracker.json(privateFields: Boolean = true): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("created", created)
    put("updated", updated)
    put("pin", pin)
    put("archived", archived)
    if (archivedAt != null) put("archivedAt", archivedAt) else put("archivedAt", JSONObject.NULL)
    put("every", every)
    put("unit", unit)
    if (first != null) put("first", first.toString()) else put("first", JSONObject.NULL)
    put("notify", notifyMe)
    put("time", time.toString())
    if (privateFields) {
        put("alertsPaused", alertsPaused)
        put("rev", rev)
        put("token", token)
        put("delivered", delivered)
        put("snooze", snooze)
        put("quick", quick)
        put("boot", boot)
    }
}

fun JSONObject.tracker(): Tracker {
    val firstStr = if (has("first") && !isNull("first")) optString("first", "").takeIf { it.isNotBlank() && it != "null" } else null
    val archivedBool = optBoolean("archived", false)
    val archivedAtVal = if (has("archivedAt") && !isNull("archivedAt")) optLong("archivedAt") else if (archivedBool) optLong("created") else null
    val createdVal = getLong("created")
    return Tracker(
        id = getString("id"),
        name = getString("name"),
        created = createdVal,
        updated = optLong("updated", createdVal),
        pin = getBoolean("pin"),
        archived = archivedBool,
        archivedAt = archivedAtVal,
        rev = optLong("rev", 0),
        every = getInt("every"),
        unit = getString("unit"),
        first = firstStr?.let { LocalDate.parse(it) },
        notifyMe = getBoolean("notify"),
        alertsPaused = optBoolean("alertsPaused", false),
        time = LocalTime.parse(getString("time")),
        token = optString("token", uuid()),
        delivered = optBoolean("delivered", false),
        snooze = optLong("snooze", 0L),
        quick = optLong("quick", -1L),
        boot = optInt("boot", -1)
    )
}

fun Cursor.entry(): Entry {
    val hasAudit = columnCount >= 10
    val atVal = getLong(2)
    return Entry(
        id = getString(0),
        owner = getString(1),
        at = atVal,
        note = if (isNull(3)) "" else getString(3),
        zone = if (isNull(4)) ZoneId.systemDefault().id else getString(4),
        offset = if (isNull(5)) atVal.local().offset.totalSeconds else getInt(5),
        rev = getLong(6),
        createdAt = if (hasAudit && !isNull(7)) getLong(7) else atVal,
        updatedAt = if (hasAudit && !isNull(8)) getLong(8) else atVal,
        source = if (hasAudit && !isNull(9)) getString(9) else "manual"
    )
}

fun Cursor.tracker(): Tracker = JSONObject(getString(0)).tracker()

const val stale = "This activity changed. Review the latest version."

class EntryChangedException(val entryId: String, message: String = "Entry changed. Review History.") :
    IllegalArgumentException(message)

typealias DB = SQLiteDatabase

fun DB.one(sql: String, vararg args: String): String? =
    rawQuery(sql, args).use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }

fun DB.find(id: String): Tracker? =
    one("SELECT data FROM trackers WHERE id=?", id)?.let { JSONObject(it).tracker() }

fun DB.latest(id: String): String? =
    one("SELECT id FROM entries WHERE owner=? ORDER BY at DESC, id DESC LIMIT 1", id)

fun DB.insertEntry(e: Entry) {
    execSQL(
        "INSERT INTO entries(id,owner,at,note,zone,offset,rev,createdAt,updatedAt,source) VALUES(?,?,?,?,?,?,?,?,?,?)",
        arrayOf(e.id, e.owner, e.at, e.note, e.zone, e.offset, e.rev, e.createdAt, e.updatedAt, e.source)
    )
}

fun DB.updateTracker(a: Tracker) {
    execSQL("UPDATE trackers SET data=? WHERE id=?", arrayOf(a.json().toString(), a.id))
}

fun DB.addTracker(a: Tracker) {
    execSQL("INSERT INTO trackers(id,data) VALUES(?,?)", arrayOf(a.id, a.json().toString()))
}

class Store(val ctx: Context) : SQLiteOpenHelper(ctx, "since.db", null, SCHEMA_VERSION) {
    val changes = MutableStateFlow(0L)
    val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override fun onConfigure(db: DB) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: DB) = with(db) {
        execSQL("CREATE TABLE trackers(id TEXT PRIMARY KEY, data TEXT NOT NULL)")
        execSQL(
            """CREATE TABLE entries(
                id TEXT PRIMARY KEY,
                owner TEXT REFERENCES trackers(id) ON DELETE CASCADE,
                at INTEGER NOT NULL,
                note TEXT,
                zone TEXT,
                offset INTEGER,
                rev INTEGER,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                source TEXT NOT NULL,
                UNIQUE(owner, at)
            )"""
        )
        execSQL("CREATE INDEX IF NOT EXISTS entries_owner_at ON entries(owner, at DESC)")
        execSQL("CREATE INDEX IF NOT EXISTS timeline ON entries(at DESC, id)")
        execSQL(
            """CREATE TABLE receipts(
                req TEXT PRIMARY KEY,
                owner TEXT REFERENCES trackers(id) ON DELETE CASCADE,
                entry TEXT,
                prior TEXT,
                expiry INTEGER
            )"""
        )
        execSQL("CREATE TABLE meta(epoch TEXT NOT NULL, version INTEGER NOT NULL)")
        execSQL("INSERT INTO meta(epoch, version) VALUES(?, 0)", arrayOf(uuid()))
    }

    override fun onUpgrade(db: DB, oldVersion: Int, newVersion: Int) {
        // Explicit non-destructive migrations only.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE entries ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE entries ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE entries ADD COLUMN source TEXT NOT NULL DEFAULT 'manual'")
            db.execSQL("UPDATE entries SET createdAt=at, updatedAt=at WHERE createdAt=0")
            db.execSQL("CREATE INDEX IF NOT EXISTS entries_owner_at ON entries(owner, at DESC)")
        }
        if (oldVersion > newVersion) {
            error("Unsupported schema downgrade from $oldVersion to $newVersion")
        }
    }

    fun epoch(db: DB = readableDatabase): String =
        db.one("SELECT epoch FROM meta LIMIT 1") ?: ""

    @Synchronized
    fun <T> write(block: DB.() -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        val result = try {
            val value = db.block()
            db.execSQL("UPDATE meta SET version = version + 1")
            db.setTransactionSuccessful()
            value
        } finally {
            db.endTransaction()
        }
        changes.value++
        return result
    }

    fun rows(db: DB = readableDatabase): List<Row> =
        db.rawQuery(
            """SELECT data,
                (SELECT max(at) FROM entries WHERE owner=t.id),
                (SELECT count(*) FROM entries WHERE owner=t.id)
               FROM trackers t""",
            null
        ).use {
            buildList {
                while (it.moveToNext()) {
                    add(
                        Row(
                            a = it.tracker(),
                            last = if (it.isNull(1)) null else it.getLong(1),
                            count = it.getInt(2)
                        )
                    )
                }
            }
        }

    fun entryById(id: String): Entry? =
        readableDatabase.rawQuery(
            "SELECT id,owner,at,note,zone,offset,rev,createdAt,updatedAt,source FROM entries WHERE id=?",
            arrayOf(id)
        ).use { if (it.moveToFirst()) it.entry() else null }

    fun findDuplicateEntry(owner: String, at: Long, excludeId: String? = null): Entry? =
        if (excludeId == null) {
            readableDatabase.rawQuery(
                "SELECT id,owner,at,note,zone,offset,rev,createdAt,updatedAt,source FROM entries WHERE owner=? AND at=?",
                arrayOf(owner, at.toString())
            )
        } else {
            readableDatabase.rawQuery(
                "SELECT id,owner,at,note,zone,offset,rev,createdAt,updatedAt,source FROM entries WHERE owner=? AND at=? AND id!=?",
                arrayOf(owner, at.toString(), excludeId)
            )
        }.use { if (it.moveToFirst()) it.entry() else null }

    fun history(id: String = "", start: LocalDate? = null, end: LocalDate? = null, limit: Int = 50): List<Entry> {
        val zone = ZoneId.systemDefault()
        val safeLimit = limit.coerceAtLeast(1)
        val from = start?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MIN_VALUE
        val until = when {
            end == null -> Long.MAX_VALUE
            end == LocalDate.MAX -> Long.MAX_VALUE
            else -> end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        }
        val sql = if (id == "") {
            "SELECT id,owner,at,note,zone,offset,rev,createdAt,updatedAt,source FROM entries WHERE at >= ? AND at < ? ORDER BY at DESC, id LIMIT ?"
        } else {
            "SELECT id,owner,at,note,zone,offset,rev,createdAt,updatedAt,source FROM entries WHERE at >= ? AND at < ? AND owner=? ORDER BY at DESC, id LIMIT ?"
        }
        val args = if (id == "") {
            arrayOf(from.toString(), until.toString(), safeLimit.toString())
        } else {
            arrayOf(from.toString(), until.toString(), id, safeLimit.toString())
        }
        return readableDatabase.rawQuery(sql, args).use {
            buildList { while (it.moveToNext()) add(it.entry()) }
        }
    }

    fun allEntriesForExport(db: DB = readableDatabase): List<Entry> =
        db.rawQuery(
            "SELECT id,owner,at,note,zone,offset,rev,createdAt,updatedAt,source FROM entries ORDER BY at ASC, id ASC",
            null
        ).use {
            buildList { while (it.moveToNext()) add(it.entry()) }
        }

    fun save(a: Tracker, create: Boolean, firstLog: Long?) = write {
        val ts = now()
        val trimmedName = a.name.trim()
        require(characters(trimmedName) in 1..80) { "Activity name must be 1–80 characters." }
        if (a.every != 0) {
            val max = limits[a.unit] ?: error("Unknown interval unit: ${a.unit}")
            require(a.every in 1..max) { "Interval must be between 1 and $max." }
        }
        if (create) {
            val cleaned = a.copy(
                name = trimmedName,
                created = ts,
                updated = ts,
                archivedAt = if (a.archived) ts else null,
                alertsPaused = false
            )
            addTracker(cleaned)
            if (firstLog != null) {
                require(firstLog <= ts) { "Choose a time in the past." }
                insertEntry(Entry(owner = cleaned.id, at = firstLog, createdAt = ts, updatedAt = ts, source = "initial"))
            }
        } else {
            val old = find(a.id)
            require(old != null && old.rev == a.rev) { stale }
            val reset = old.every != a.every || old.unit != a.unit || (old.first != a.first && latest(a.id) == null)
            val clearedRepeat = a.every == 0
            val alertsUnpaused = if (a.notifyMe && (!old.notifyMe || old.alertsPaused != a.alertsPaused)) a.alertsPaused else old.alertsPaused
            val archivedAtVal = when {
                a.archived && old.archivedAt == null -> ts
                !a.archived -> null
                else -> old.archivedAt
            }
            val next = a.copy(
                name = trimmedName,
                updated = ts,
                archivedAt = archivedAtVal,
                first = if (clearedRepeat) null else a.first,
                notifyMe = if (clearedRepeat) false else a.notifyMe,
                alertsPaused = if (clearedRepeat || !a.notifyMe) false else alertsUnpaused,
                rev = a.rev + 1,
                token = uuid(),
                delivered = old.delivered,
                snooze = old.snooze
            )
            updateTracker(
                when {
                    reset -> next.reset()
                    !next.notifyMe || next.archived || next.alertsPaused -> next.copy(snooze = 0)
                    else -> next
                }
            )
        }
    }

    fun log(a: Tracker, req: String, manual: Entry? = null, ttl: Long = 8_000L, alert: Boolean = false) = write {
        if (one("SELECT entry FROM receipts WHERE req=?", req) != null) return@write
        val current = find(a.id)
        require(current != null && !current.archived && current.rev == a.rev && (!alert || current.token == a.token)) { stale }
        val ts = now()
        val tick = SystemClock.elapsedRealtime()
        val boot = Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, -1)
        if (manual == null && !alert) {
            require(current.boot != boot || boot < 0 || tick - current.quick !in 0..2999) {
                "Already logged. Use Log earlier for a second entry."
            }
        }
        val source = when {
            alert -> "notification"
            manual != null -> "manual"
            else -> "quick"
        }
        val e = manual?.copy(createdAt = ts, updatedAt = ts, source = source)
            ?: Entry(owner = a.id, at = ts, createdAt = ts, updatedAt = ts, source = source)
        require(e.at <= ts && e.owner == a.id) { "Choose a time in the past." }
        require(characters(e.note) <= 1000) { "Keep note under 1,000 characters." }
        insertEntry(e)
        val next = current.copy(
            updated = ts,
            rev = current.rev + 1,
            token = uuid(),
            quick = if (manual == null) tick else current.quick,
            boot = if (manual == null) boot else current.boot
        )
        updateTracker(if (latest(a.id) == e.id) next.reset() else next)
        execSQL("UPDATE receipts SET prior=NULL WHERE expiry<? AND prior IS NOT NULL", arrayOf(ts.toString()))
        execSQL(
            "INSERT INTO receipts(req,owner,entry,prior,expiry) VALUES(?,?,?,?,?)",
            arrayOf(req, a.id, e.id, current.json().toString(), ts + ttl)
        )
    }

    fun undo(req: String) = write {
        rawQuery("SELECT owner,entry,prior,expiry FROM receipts WHERE req=?", arrayOf(req)).use {
            require(it.moveToFirst() && !it.isNull(2) && it.getLong(3) >= now()) { "Undo expired. Review History." }
            val a = find(it.getString(0)) ?: error(stale)
            val entryId = it.getString(1)
            val old = JSONObject(it.getString(2)).tracker()
            val wasLatest = latest(a.id) == entryId
            if (delete("entries", "id=? AND rev=0", arrayOf(entryId)) != 1) {
                throw EntryChangedException(entryId)
            }
            val applicable = a.every == old.every && a.unit == old.unit && a.first == old.first && a.notifyMe == old.notifyMe
            val next = a.copy(
                updated = now(),
                rev = a.rev + 1,
                token = uuid(),
                quick = old.quick,
                boot = old.boot
            )
            updateTracker(
                when {
                    !wasLatest -> next
                    applicable -> next.copy(delivered = old.delivered, snooze = old.snooze)
                    else -> next.reset()
                }
            )
            execSQL("UPDATE receipts SET prior=NULL WHERE req=?", arrayOf(req))
        }
    }

    fun correct(a: Tracker, e: Entry, remove: Boolean) = write {
        val current = find(a.id)
        require(current != null && current.rev == a.rev && e.owner == a.id) { stale }
        val ts = now()
        val latestBefore = latest(a.id)
        val original = one("SELECT at FROM entries WHERE id=?", e.id)?.toLong()
        require(delete("entries", "id=? AND owner=? AND rev=?", arrayOf(e.id, a.id, e.rev.toString())) == 1) { stale }
        if (!remove) {
            require(e.at <= ts) { "Choose a time in the past." }
            require(characters(e.note) <= 1000) { "Keep note under 1,000 characters." }
            insertEntry(e.copy(rev = e.rev + 1, updatedAt = ts))
        }
        val next = current.copy(updated = ts, rev = current.rev + 1, token = uuid())
        updateTracker(
            if (latestBefore != latest(a.id) || (latestBefore == e.id && original != e.at)) next.reset()
            else next
        )
    }

    fun purge(a: Tracker) = write {
        val current = find(a.id)
        require(current != null && current.rev == a.rev && current.archived) { stale }
        delete("trackers", "id=?", arrayOf(a.id))
    }

    fun replaceAll(bundle: BackupBundle): Int = write {
        execSQL("DELETE FROM receipts")
        execSQL("DELETE FROM entries")
        execSQL("DELETE FROM trackers")
        val newEpoch = uuid()
        execSQL("UPDATE meta SET epoch=?", arrayOf(newEpoch))
        for (a in bundle.activities) {
            val paused = a.notifyMe && a.every > 0 && !a.archived
            val imported = a.copy(
                rev = 0,
                token = uuid(),
                delivered = false,
                snooze = 0,
                quick = -1,
                boot = -1,
                alertsPaused = paused
            )
            addTracker(imported)
        }
        for (e in bundle.entries) {
            insertEntry(e.copy(rev = 0))
        }
        bundle.activities.count { it.notifyMe && it.every > 0 && !it.archived }
    }

    fun eraseAll() {
        write {
            execSQL("DELETE FROM receipts")
            execSQL("DELETE FROM entries")
            execSQL("DELETE FROM trackers")
            execSQL("UPDATE meta SET epoch=?", arrayOf(uuid()))
        }
        prefs.edit().clear().apply()
    }

    fun exportSnapshot(): BackupBundle {
        val db = readableDatabase
        val activities = rows(db).map { it.a }
        val entries = allEntriesForExport(db)
        return BackupBundle(
            formatVersion = BACKUP_FORMAT_VERSION,
            exportedAt = now(),
            activities = activities,
            entries = entries
        )
    }

    companion object {
        const val SCHEMA_VERSION = 2

        @Volatile
        private var instance: Store? = null

        fun get(c: Context): Store =
            instance ?: synchronized(this) { instance ?: Store(c.applicationContext).also { instance = it } }
    }
}
