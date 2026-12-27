package local.since

import android.content.Context
import android.database.Cursor
import android.database.sqlite.*
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.time.*
import kotlinx.coroutines.flow.MutableStateFlow

fun Tracker.json(privateFields:Boolean=true) = JSONObject().apply {
    put("id",id); put("name",name); put("created",created); put("pin",pin); put("archived",archived)
    put("every",every); put("unit",unit); put("first",first?.toString()); put("notify",notifyMe); put("time",time.toString())
    if(privateFields) {
        put("rev",rev); put("token",token); put("delivered",delivered); put("snooze",snooze)
        put("quick",quick); put("boot",boot)
    }
}
fun JSONObject.tracker() = Tracker(getString("id"),getString("name"),getLong("created"),getBoolean("pin"),
    getBoolean("archived"),optLong("rev"),getInt("every"),getString("unit"),
    if(has("first")) LocalDate.parse(getString("first")) else null,getBoolean("notify"),LocalTime.parse(getString("time")),
    optString("token",uuid()),optBoolean("delivered"),optLong("snooze"),optLong("quick",-1),optInt("boot",-1))
fun Cursor.entry() = Entry(getString(1),getLong(2),getString(3),getString(0),getString(4),getInt(5),getLong(6))
fun Cursor.tracker() = JSONObject(getString(0)).tracker()
fun characters(s:String):Int {
    val iterator=android.icu.text.BreakIterator.getCharacterInstance()
    iterator.setText(s)
    var n=0
    while(iterator.next()!=android.icu.text.BreakIterator.DONE) n++
    return n
}

const val stale="This activity changed. Review the latest version."
typealias DB = SQLiteDatabase
fun DB.one(sql:String,vararg args:String) = rawQuery(sql,args).use { if(it.moveToFirst()) it.getString(0) else null }
fun DB.find(id:String) = one("SELECT data FROM trackers WHERE id=?",id)?.let { JSONObject(it).tracker() }
fun DB.latest(id:String) = one("SELECT id FROM entries WHERE owner=? ORDER BY at DESC LIMIT 1",id)
fun DB.insertEntry(e:Entry) = execSQL("INSERT INTO entries VALUES(?,?,?,?,?,?,?)",
    arrayOf(e.id,e.owner,e.at,e.note,e.zone,e.offset,e.rev))
fun DB.updateTracker(a:Tracker) = execSQL("UPDATE trackers SET data=? WHERE id=?",arrayOf(a.json().toString(),a.id))
fun DB.addTracker(a:Tracker) = execSQL("INSERT INTO trackers VALUES(?,?)",arrayOf(a.id,a.json().toString()))

class Store(val ctx:Context):SQLiteOpenHelper(ctx,"since.db",null,1) {
    val changes=MutableStateFlow(0L)
    val prefs=ctx.getSharedPreferences("settings",0)
    override fun onConfigure(db:DB) = db.setForeignKeyConstraintsEnabled(true)
    override fun onCreate(db:DB) = with(db) {
        execSQL("CREATE TABLE trackers(id TEXT PRIMARY KEY,data TEXT NOT NULL)")
        execSQL("CREATE TABLE entries(id TEXT PRIMARY KEY,owner TEXT REFERENCES trackers(id) ON DELETE CASCADE,at INTEGER NOT NULL,note TEXT,zone TEXT,offset INTEGER,rev INTEGER,UNIQUE(owner,at))")
        execSQL("CREATE INDEX timeline ON entries(at DESC,id)")
        execSQL("CREATE TABLE receipts(req TEXT PRIMARY KEY,owner TEXT REFERENCES trackers(id) ON DELETE CASCADE,entry TEXT,prior TEXT,expiry INTEGER)")
        execSQL("CREATE TABLE meta(epoch TEXT,version INTEGER)")
        execSQL("INSERT INTO meta VALUES(?,0)",arrayOf(uuid()))
    }
    override fun onUpgrade(db:DB,old:Int,new:Int) { error("Unsupported schema") }
    @Synchronized fun <T> write(block:DB.()->T):T {
        val db=writableDatabase
        db.beginTransaction()
        val result=try {
            val value=db.block()
            db.execSQL("UPDATE meta SET version=version+1")
            db.setTransactionSuccessful()
            value
        } finally { db.endTransaction() }
        changes.value++
        return result
    }
    fun rows(db:DB=readableDatabase) = db.rawQuery("""SELECT data,
        (SELECT max(at) FROM entries WHERE owner=t.id),
        (SELECT count(*) FROM entries WHERE owner=t.id) FROM trackers t""",null).use {
        buildList { while(it.moveToNext()) add(Row(it.tracker(),if(it.isNull(1)) null else it.getLong(1),it.getInt(2))) }
    }
    fun history(id:String="",start:LocalDate?=null,end:LocalDate?=null,limit:Int=50):List<Entry> {
        val zone=ZoneId.systemDefault()
        val from=start?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MIN_VALUE
        val until=end?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MAX_VALUE
        val where=if(id=="") "" else "AND owner=?"
        return readableDatabase.rawQuery("SELECT * FROM entries WHERE at >= $from AND at < $until $where ORDER BY at DESC,id LIMIT $limit",
            if(id=="") null else arrayOf(id)).use { buildList { while(it.moveToNext()) add(it.entry()) } }
    }
    fun save(a:Tracker,create:Boolean,firstLog:Long?) = write {
        if(create) {
            addTracker(a)
            if(firstLog!=null) {
                require(firstLog<=now())
                insertEntry(Entry(a.id,firstLog))
            }
        } else {
            val old=find(a.id)
            require(old!=null && old.rev==a.rev){stale}
            val reset=old.every!=a.every || old.unit!=a.unit || (old.first!=a.first && latest(a.id)==null)
            val next=a.copy(rev=a.rev+1,token=uuid(),delivered=old.delivered,snooze=old.snooze)
            updateTracker(if(reset) next.reset() else if(!a.notifyMe || a.archived) next.copy(snooze=0) else next)
        }
    }
    fun log(a:Tracker,req:String,manual:Entry?=null,ttl:Long=8000,alert:Boolean=false) = write {
        if(one("SELECT entry FROM receipts WHERE req=?",req)!=null) return@write
        val current=find(a.id)
        require(current!=null && !current.archived && current.rev==a.rev && (!alert || current.token==a.token)){stale}
        val tick=SystemClock.elapsedRealtime()
        val boot=Settings.Global.getInt(ctx.contentResolver,Settings.Global.BOOT_COUNT,-1)
        if(manual==null) require(current.boot!=boot || tick-current.quick !in 0..2999){"Already logged. Use Log earlier for a second entry."}
        val e=manual ?: Entry(a.id,now())
        require(e.at<=now() && e.owner==a.id)
        insertEntry(e)
        val next=current.copy(rev=a.rev+1,token=uuid(),quick=if(manual==null) tick else current.quick,boot=if(manual==null) boot else current.boot)
        updateTracker(if(latest(a.id)==e.id) next.reset() else next)
        execSQL("UPDATE receipts SET prior=NULL WHERE expiry<? AND prior IS NOT NULL",arrayOf(now()))
        execSQL("INSERT INTO receipts VALUES(?,?,?,?,?)",arrayOf(req,a.id,e.id,current.json().toString(),now()+ttl))
    }
    fun undo(req:String) = write {
        rawQuery("SELECT owner,entry,prior,expiry FROM receipts WHERE req=?",arrayOf(req)).use {
            require(it.moveToFirst() && !it.isNull(2) && it.getLong(3)>=now()){"Undo expired. Review History."}
            val a=find(it.getString(0))!!
            val id=it.getString(1)
            val old=JSONObject(it.getString(2)).tracker()
            val wasLatest=latest(a.id)==id
            require(delete("entries","id=? AND rev=0",arrayOf(id))==1){"Entry changed. Review History."}
            val applicable=a.every==old.every && a.unit==old.unit && a.first==old.first && a.notifyMe==old.notifyMe
            val next=a.copy(rev=a.rev+1,token=uuid())
            updateTracker(when {
                !wasLatest -> next
                applicable -> next.copy(delivered=old.delivered,snooze=old.snooze)
                else -> next.reset()
            })
            execSQL("UPDATE receipts SET prior=NULL WHERE req=?",arrayOf(req))
        }
    }
    fun correct(a:Tracker,e:Entry,remove:Boolean) = write {
        val current=find(a.id)
        require(current!=null && current.rev==a.rev && e.owner==a.id){stale}
        val latestBefore=latest(a.id)
        val original=one("SELECT at FROM entries WHERE id=?",e.id)?.toLong()
        require(delete("entries","id=? AND owner=? AND rev=?",arrayOf(e.id,a.id,e.rev.toString()))==1){stale}
        if(!remove) {
            require(e.at<=now())
            insertEntry(e.copy(rev=e.rev+1))
        }
        val next=current.copy(rev=a.rev+1,token=uuid())
        updateTracker(if(latestBefore!=latest(a.id) || (latestBefore==e.id && original!=e.at)) next.reset() else next)
    }
    fun purge(a:Tracker) = write {
        require(find(a.id)?.rev==a.rev && a.archived){stale}
        delete("trackers","id=?",arrayOf(a.id))
    }
    companion object {
        @Volatile private var instance:Store?=null
        fun get(c:Context) = instance ?: synchronized(this) { instance ?: Store(c.applicationContext).also { instance=it } }
    }
}
