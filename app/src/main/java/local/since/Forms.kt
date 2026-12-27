package local.since

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.time.*

@Composable fun Header(title:String,back:()->Unit,actions:@Composable RowScope.()->Unit={}) {
    Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
        Symbol(Icons.AutoMirrored.Outlined.ArrowBack,"Back",back)
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
        actions()
    }
}
@Composable fun Guard(title:String,dirty:Boolean,back:()->Unit) {
    var confirm by remember { mutableStateOf(false) }
    fun exit(){ if(dirty) confirm=true else back() }
    BackHandler { exit() }
    Header(title,::exit)
    if(confirm) Confirm("Discard changes?","Your edits haven’t been saved.","Discard",{confirm=false},back)
}
@Composable fun Toggle(label:String,value:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable { change(!value) },verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f))
        Switch(value,change)
    }
}
@Composable fun Chips(labels:List<String>,selected:String,change:(String)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        labels.forEach { s -> FilterChip(selected==s,{change(s)},{Text(s)}) }
    }
}
@Composable fun PickDate(value:String,empty:String,change:(String)->Unit) {
    val c=LocalContext.current
    val date=value.date() ?: LocalDate.now()
    OutlinedButton(onClick={
        DatePickerDialog(c,{_,y,m,d -> change(LocalDate.of(y,m+1,d).toString()) },date.year,date.monthValue-1,date.dayOfMonth).show()
    }) { Icon(Icons.Outlined.CalendarToday,null,Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if(value=="") empty else date.pretty()) }
}
@Composable fun PickTime(value:String,change:(String)->Unit) {
    val c=LocalContext.current
    val time=LocalTime.parse(value)
    val full=DateFormat.is24HourFormat(c)
    OutlinedButton(onClick={
        TimePickerDialog(c,{_,h,m -> change(LocalTime.of(h,m).toString())},time.hour,time.minute,full).show()
    }) { Icon(Icons.Outlined.Schedule,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text(time.format(java.time.format.DateTimeFormatter.ofPattern(if(full)"HH:mm" else "h:mm a"))) }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Moment(date:String,time:String,setDate:(String)->Unit,setTime:(String)->Unit):Long? {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        PickDate(date,"Date",setDate); PickTime(time,setTime)
    }
    val local=LocalDateTime.parse(date+"T"+time)
    val offsets=ZoneId.systemDefault().rules.getValidOffsets(local)
    var choice by rememberSaveable(date,time) { mutableIntStateOf(0) }
    if(offsets.isEmpty()) { Meta("This time doesn’t exist here. Choose another time.",colors.error); return null }
    if(offsets.size>1) {
        Meta("This time occurs twice. Choose an offset.")
        val labels=offsets.map { it.toString() }
        Chips(labels,labels[choice]){choice=labels.indexOf(it)}
    }
    val ms=local.toInstant(offsets[choice]).toEpochMilli()
    if(ms>now()) { Meta("Choose a time in the past.",colors.error); return null }
    return ms
}
fun Long.minute()=local().toLocalTime().withNano(0).withSecond(0).toString()
fun normalized(s:String)=java.text.Normalizer.normalize(s.trim(),java.text.Normalizer.Form.NFKC).lowercase()

@Composable fun ActivityForm(row:Row?,seed:String,rows:List<Row>,store:Store,back:()->Unit,open:(String)->Unit,commit:Commit,saved:(Tracker)->Unit) {
    val raw by rememberSaveable { mutableStateOf((row?.a ?: Tracker(name=seed,time=LocalTime.parse(store.prefs.getString("time","09:00")))).json().toString()) }
    val a=remember(raw){org.json.JSONObject(raw).tracker()}
    var name by rememberSaveable { mutableStateOf(a.name) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var day by rememberSaveable { mutableStateOf(now().day().toString()) }
    var time by rememberSaveable { mutableStateOf(now().minute()) }
    var repeat by rememberSaveable { mutableStateOf(a.every>0) }
    var number by rememberSaveable { mutableStateOf(if(a.every==0) "7" else a.every.toString()) }
    var unit by rememberSaveable { mutableStateOf(a.unit) }
    var first by rememberSaveable { mutableStateOf(a.first?.toString().orEmpty()) }
    var notify by rememberSaveable { mutableStateOf(a.notifyMe) }
    var preferred by rememberSaveable { mutableStateOf(a.time.toString()) }
    var warning by remember { mutableStateOf(false) }
    var duplicate by remember { mutableStateOf<Tracker?>(null) }
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ warning=!it }
    val focus=remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val n=if(repeat) number.toIntOrNull() ?: 0 else 0
    val max=limits.getValue(unit)
    val valid=!repeat || n in 1..max
    val next=a.copy(name=name.trim(),every=n,unit=unit,first=if(repeat)first.date() else null,
        notifyMe=repeat && notify,time=LocalTime.parse(preferred))
    Guard(if(row==null)"Add activity" else "Edit activity",next!=a || mode!=0 || repeat!=(a.every>0),back)
    Column(pad.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        val size=characters(name.trim())
        OutlinedTextField(name,{name=it},Modifier.fillMaxWidth().focusRequester(focus),label={Text("Activity name")},singleLine=true,
            isError=size>80,supportingText={Text("$size / 80")})
        var chosen:Long?=null
        if(row==null) {
            Text("First entry",style=MaterialTheme.typography.titleMedium)
            listOf("No entry yet","Done now","Choose date and time").forEachIndexed { i,label ->
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable {mode=i},verticalAlignment=Alignment.CenterVertically){
                    RadioButton(mode==i,{mode=i});Text(label)
                }
            }
            if(mode==2) chosen=Moment(day,time,{day=it},{time=it})
        }
        HorizontalDivider()
        Toggle("Repeat after",repeat){repeat=it}
        if(repeat) {
            OutlinedTextField(number,{if(it.length<=5 && it.all(Char::isDigit)) number=it},Modifier.fillMaxWidth(),
                label={Text("Interval · 1–$max")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,isError=!valid)
            Chips(limits.keys.toList(),unit){unit=it}
            val anchor=row?.last ?: if(mode==1) now() else chosen
            if(anchor==null && mode==0) {
                PickDate(first,"Optional first due date"){first=it}
                if(first!="") TextButton(onClick={first=""}){Text("Clear first due date")}
            }
            if(valid) Meta(next.due(anchor)?.let { "Next due · "+it.pretty() } ?: "Starts after your first log",green)
            Toggle("Notify me",notify){
                notify=it
                if(it && !store.ctx.allowed()) {
                    if(android.os.Build.VERSION.SDK_INT>=33) request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else warning=true
                }
            }
            if(notify) {
                PickTime(preferred){preferred=it}
                Meta("Android may deliver reminders later.")
                if(warning || !store.ctx.allowed()) Meta("You can still save. Enable alerts in Settings → Notifications.",colors.error)
            }
        }
        fun submit() {
            val at=if(mode==1) now() else chosen
            commit("",{store.save(next,row==null,at)},{saved(next)})
        }
        Button(onClick={
            duplicate=rows.map { it.a }.find { !it.archived && it.id!=a.id && normalized(it.name)==normalized(next.name) }
            if(duplicate==null) submit()
        },modifier=Modifier.fillMaxWidth().heightIn(min=54.dp),enabled=size in 1..80 && valid && (mode!=2 || chosen!=null)) {Text("Save activity")}
        Spacer(Modifier.height(24.dp))
        duplicate?.let { other ->
            AlertDialog(onDismissRequest={duplicate=null},title={Text("Activity already exists")},text={Text(other.name)},
                confirmButton={TextButton(onClick={duplicate=null;submit()}){Text(if(row==null)"Create anyway" else "Save anyway")}},
                dismissButton={TextButton(onClick={open(other.id)}){Text("Open existing")}})
        }
    }
}

@Composable fun EntryForm(store:Store,id:String,editing:Boolean,back:()->Unit,commit:Commit,log:(Tracker,Entry?)->Unit) {
    var data by remember { mutableStateOf<Triple<Tracker,Entry?,List<Entry>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        try {
            data=withContext(Dispatchers.IO) {
                val db=store.readableDatabase
                val e=if(editing) db.rawQuery("SELECT * FROM entries WHERE id=?",arrayOf(id)).use { check(it.moveToFirst());it.entry() } else null
                val a=db.find(e?.owner ?: id)!!
                Triple(a,e,store.history(a.id,limit=2))
            }
        } catch(_:Exception){failed=true}
    }
    if(failed){Header("Entry unavailable",back);return}
    val (a,e,latest)=data ?: return
    val initial=e?.at ?: now()
    var original by rememberSaveable { mutableLongStateOf(initial) }
    var revision by rememberSaveable { mutableLongStateOf(a.rev) }
    var day by rememberSaveable { mutableStateOf(initial.day().toString()) }
    var time by rememberSaveable { mutableStateOf(initial.minute()) }
    var note by rememberSaveable { mutableStateOf(e?.note.orEmpty()) }
    var changed by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Guard(if(editing)"Edit entry" else "Log earlier",changed || note!=e?.note.orEmpty(),back)
    Column(pad.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Heading(a.name)
        if(e!=null) {
            Meta(stamp(e.at))
            if(e.zone!=ZoneId.systemDefault().id) Meta("Originally "+Instant.ofEpochMilli(e.at).atOffset(ZoneOffset.ofTotalSeconds(e.offset)).toLocalDateTime()+" · "+e.zone)
        }
        val picked=Moment(day,time,{day=it;changed=true},{time=it;changed=true})
        val ms=if(editing && !changed && original<=now()) original else picked
        val other=latest.find { it.id!=e?.id }?.at
        if(ms!=null && other!=null && ms<other && !editing) Meta("This adds history. Your next date stays the same.")
        if(a.every>0 && ms!=null) Meta("Next due · "+a.due(maxOf(other ?: Long.MIN_VALUE,ms))?.pretty(),green)
        val size=characters(note)
        OutlinedTextField(note,{note=it},Modifier.fillMaxWidth(),label={Text("Note (optional)")},minLines=3,isError=size>1000,supportingText={Text("$size / 1000")})
        val expected=a.copy(rev=revision)
        Button(onClick={
            if(ms!=null) {
                if(e==null) log(expected,Entry(a.id,ms,note))
                else {
                    val updated=if(ms==e.at) e.copy(note=note) else Entry(a.id,ms,note,e.id,rev=e.rev)
                    commit("Entry saved",{store.correct(expected,updated,false)},back)
                }
            }
        },enabled=ms!=null && size<=1000,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(if(editing)"Save changes" else "Log entry")}
        if(e!=null) {
            TextButton(onClick={confirm=true}){Text("Delete entry",color=colors.error)}
            if(confirm) Confirm("Delete entry?",a.name+" · "+stamp(e.at)+"\nNext due after deletion · "+(a.due(other)?.pretty() ?: "None"),"Delete",{confirm=false}){
                confirm=false;commit("Entry deleted",{store.correct(expected,e,true)},back)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
