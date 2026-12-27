package local.since

import android.content.*
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import kotlinx.coroutines.*
import java.text.Collator
import java.time.*

class MainActivity:ComponentActivity() {
    var destination by mutableStateOf("")
    var resumed by mutableIntStateOf(0)
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        destination=intent.getStringExtra("id").orEmpty()
    }
    override fun onResume() { super.onResume(); resumed++ }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if(savedInstanceState==null) destination=intent.getStringExtra("id").orEmpty()
        setContent { Since(this) }
    }
}

val colors @Composable get()=MaterialTheme.colorScheme
val muted @Composable get()=colors.onSurfaceVariant
val green @Composable get()=colors.primary
val pad=Modifier.padding(horizontal=20.dp)
@Composable fun Symbol(image:ImageVector,label:String,click:()->Unit) {
    IconButton(onClick=click) { Icon(image,label) }
}
@Composable fun Heading(s:String) = Text(s,fontSize=32.sp,lineHeight=38.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
@Composable fun Meta(s:String,color:Color=muted) = Text(s,color=color,fontSize=14.sp,lineHeight=20.sp)
@Composable fun Section(s:String,color:Color=green) = Text(s.uppercase(),pad.padding(top=22.dp,bottom=8.dp),color,fontWeight=FontWeight.Bold,fontSize=12.sp,letterSpacing=1.3.sp)
@Composable fun FullButton(s:String,click:()->Unit) {
    Button(onClick=click,modifier=Modifier.fillMaxWidth().heightIn(min=54.dp),shape=RoundedCornerShape(17.dp)) { Text(s,fontSize=16.sp) }
}
@Composable fun Confirm(title:String,body:String,action:String,cancel:()->Unit,accept:()->Unit) {
    AlertDialog(onDismissRequest=cancel,title={Text(title)},text={Text(body)},
        confirmButton={TextButton(onClick=accept){Text(action)}},dismissButton={TextButton(onClick=cancel){Text("Cancel")}})
}
data class Feedback(val msg:String,val action:String="",val duration:Long=4000,val run:()->Unit={})
typealias Commit = (String,()->Unit,()->Unit)->Unit
@Composable fun Since(host:MainActivity) {
    val store=remember { Store.get(host) }
    val prefs=store.prefs
    var theme by remember { mutableStateOf(prefs.getString("theme","System")!!) }
    val dark=theme=="Dark" || (theme=="System" && isSystemInDarkTheme())
    val palette=if(dark) darkColorScheme(background=Color(0xff0a0a0a),surface=Color(0xff161616),primary=Color(0xff9adbc3),onPrimary=Color(0xff10382e),secondaryContainer=Color(0xff224638),onSecondaryContainer=Color(0xffc5efdc),onSurfaceVariant=Color(0xffb5b5b5),outlineVariant=Color(0xff373737),error=Color(0xffffad85))
        else lightColorScheme(background=Color(0xfff8f8f6),surface=Color(0xfff8f8f6),primary=Color(0xff195848),onPrimary=Color.White,secondaryContainer=Color(0xffdbece3),onSecondaryContainer=Color(0xff174f40),onBackground=Color(0xff171717),onSurface=Color(0xff171717),onSurfaceVariant=Color(0xff595959),outlineVariant=Color(0xffe5e5e3),error=Color(0xffa6370a))
    SideEffect {
        WindowCompat.getInsetsController(host.window,host.window.decorView).apply {
            isAppearanceLightStatusBars=!dark; isAppearanceLightNavigationBars=!dark
        }
    }
    MaterialTheme(colorScheme=palette) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var detail by rememberSaveable { mutableStateOf("") }
        var page by rememberSaveable { mutableStateOf("") }
        var selected by rememberSaveable { mutableStateOf("") }
        var seed by rememberSaveable { mutableStateOf("") }
        var query by rememberSaveable { mutableStateOf("") }
        var search by rememberSaveable { mutableStateOf(false) }
        var filter by rememberSaveable { mutableIntStateOf(0) }
        var owner by rememberSaveable { mutableStateOf("") }
        var from by rememberSaveable { mutableStateOf("") }
        var to by rememberSaveable { mutableStateOf("") }
        var limit by rememberSaveable { mutableIntStateOf(50) }
        val homeState=rememberLazyListState()
        val historyState=rememberLazyListState()
        val settingsState=rememberScrollState()
        val scope=rememberCoroutineScope()
        var rows by remember { mutableStateOf<List<Row>?>(null) }
        var entries by remember { mutableStateOf(emptyList<Entry>()) }
        var clock by remember { mutableLongStateOf(now()) }
        var busy by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf(false) }
        var refresh by remember { mutableIntStateOf(0) }
        var feedback by remember { mutableStateOf<Feedback?>(null) }
        var allowed by remember { mutableStateOf(false) }
        val version by store.changes.collectAsState()
        val resume=host.resumed
        val target=host.destination
        LaunchedEffect(target) { if(target!="") { detail=target; page=""; host.destination="" } }
        LaunchedEffect(resume,refresh) {
            allowed=host.allowed()
            withContext(Dispatchers.IO) { store.reconcile() }
        }
        LaunchedEffect(version,resume,refresh,detail,tab,owner,from,to,limit,selected) {
            try {
                val data=withContext(Dispatchers.IO) {
                    store.rows() to when {
                        detail!="" -> store.history(detail,limit=6)
                        tab==1 -> store.history(owner,from.date(),to.date(),limit+1)
                        else -> emptyList()
                    }
                }
                rows=data.first; entries=data.second; failure=false; clock=now()
            } catch(e:CancellationException){ throw e }
            catch(_:Exception){ failure=true }
        }
        LaunchedEffect(resume,version) { while(true){ clock=now(); delay(1000) } }
        LaunchedEffect(feedback) { feedback?.let { delay(it.duration); feedback=null } }
        fun back() {
            when {
                page!="" -> page=""
                detail!="" -> detail=""
                tab!=0 -> tab=0
                else -> { search=false; query="" }
            }
        }
        BackHandler(page!="" || detail!="" || tab!=0 || search) { back() }
        fun commit(message:String,write:()->Unit,after:()->Unit) {
            if(busy)return
            busy=true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { write() }
                    feedback=if(message=="") null else Feedback(message)
                    after()
                    launch(Dispatchers.IO){ store.reconcile() }
                } catch(e:CancellationException){ throw e }
                catch(e:Exception) {
                    val reason=when(e) {
                        is IllegalArgumentException -> e.message ?: "Check your input"
                        is android.database.sqlite.SQLiteConstraintException -> "Already logged at this time. Edit it in History."
                        else -> "Couldn’t save. Check storage or file."
                    }
                    feedback=Feedback(reason,"Retry",8000){commit(message,write,after)}
                } finally { busy=false }
            }
        }
        val accessibility=LocalAccessibilityManager.current
        val view=LocalView.current
        fun log(a:Tracker,e:Entry?=null) {
            val req=uuid()
            val ttl=accessibility?.calculateRecommendedTimeoutMillis(8000,true,true,true) ?: 8000
            commit("",{store.log(a,req,e,ttl)}) {
                page=""
                view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                feedback=Feedback(a.name+" logged","Undo",ttl){commit("Log undone",{store.undo(req)},{})}
            }
        }
        fun add(name:String) { seed=name; page="add" }
        val list=rows.orEmpty()
        val current=list.find { it.a.id==detail }
        val picked=list.find { it.a.id==selected }
        val isRoot=page=="" && detail==""
        Scaffold(Modifier.imePadding(),bottomBar={
            if(isRoot) NavigationBar(containerColor=colors.surface,tonalElevation=0.dp) {
                listOf("Home","History","Settings").forEachIndexed { i,label ->
                    NavigationBarItem(tab==i,{tab=i},icon={Icon(listOf(Icons.Outlined.Home,Icons.Outlined.History,Icons.Outlined.Settings)[i],null)},label={Text(label)})
                }
            }
        },snackbarHost={
            feedback?.let { f -> Snackbar(Modifier.padding(12.dp),action=if(f.action=="") null else {{TextButton(onClick={feedback=null; f.run()}) { Text(f.action,color=colors.inversePrimary) }}}){Text(f.msg)} }
        }) { insets ->
            Box(Modifier.fillMaxSize().padding(insets),contentAlignment=Alignment.TopCenter) {
                Column(Modifier.widthIn(max=760.dp).fillMaxSize()) {
                    when {
                        failure -> { Heading("Can’t open history"); FullButton("Retry"){ refresh++ } }
                        rows==null -> CircularProgressIndicator()
                        page=="add" || page=="edit" -> ActivityForm(if(page=="edit") current else null,seed,list,store,::back,{page="";detail=it},::commit) { a ->
                            page=""
                            feedback=Feedback(a.name+" saved","View"){detail=a.id}
                        }
                        page=="entry" || page=="earlier" -> EntryForm(store,selected,page=="entry",::back,::commit,::log)
                        page=="archive" -> Archived(list.filter { it.a.archived },store,::back,::commit)
                        current!=null -> Detail(current,entries.filter{it.owner==detail},clock,allowed,store,::back,::commit,{log(current.a)}) { action ->
                            when(action) {
                                "history" -> {owner=detail; from=""; to=""; limit=50; detail=""; tab=1; scope.launch { historyState.scrollToItem(0) }}
                                "edit" -> page="edit"
                                "earlier" -> {selected=detail;page="earlier"}
                                else -> {selected=action;page="entry"}
                            }
                        }
                        detail!="" -> { Text("Activity unavailable",pad); FullButton("Back"){back()} }
                        tab==0 -> Home(list.filterNot { it.a.archived },clock,homeState,search,query,filter,
                            {search=!search; query=""},{query=it},{filter=it},::add,{detail=it},{log(it)})
                        tab==1 -> History(list,entries,historyState,owner,from,to,limit,{id,start,end ->
                            owner=id;from=start;to=end;limit=50;scope.launch { historyState.scrollToItem(0) }
                        },{limit+=50},{selected=it;page="entry"})
                        else -> SettingsScreen(store,list,settingsState,theme,{theme=it},allowed,{page="archive"},::commit,{feedback=Feedback(it,duration=7000)}) {
                            owner="";from="";to="";query="";filter=0;search=false;tab=0;refresh++
                        }
                    }
                }
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
fun String.date()=takeIf { isNotBlank() }?.let { LocalDate.parse(it) }

@Composable fun Home(rows:List<Row>,clock:Long,state:LazyListState,search:Boolean,query:String,filter:Int,
    toggle:()->Unit,type:(String)->Unit,choose:(Int)->Unit,add:(String)->Unit,open:(String)->Unit,log:(Tracker)->Unit) {
    Row(pad.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.weight(1f)){ Heading("Since") }
        Symbol(if(search) Icons.Outlined.Close else Icons.Outlined.Search,if(search)"Close search" else "Search",toggle)
        Spacer(Modifier.width(6.dp))
        FilledIconButton(onClick={add("")},modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.Add,"Add activity") }
    }
    if(search) OutlinedTextField(query,type,pad.fillMaxWidth(),placeholder={Text("Search activities")},singleLine=true,shape=RoundedCornerShape(16.dp))
    if(rows.isEmpty() && !search) {
        Welcome(add)
        return
    }
    Row(pad.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf("All","Due","Pinned").forEachIndexed { i,s ->
            FilterChip(filter==i,{choose(i)},{Text(s,Modifier.padding(horizontal=8.dp))},shape=CircleShape)
        }
    }
    val today=clock.day()
    val groups=remember(rows,today,filter,query) {
        val collator=Collator.getInstance()
        rows.filter { it.a.name.contains(query.trim(),true) && when(filter){1 -> it.group(today)<=1;2 -> it.a.pin;else -> true} }
            .groupBy { it.group(today) }.toSortedMap().mapValues { (g,items) ->
                items.sortedWith(compareByDescending<Row>{it.a.pin}.thenBy { when(g){
                    1 -> it.a.time.toSecondOfDay().toLong()
                    3 -> -(it.last ?: 0)
                    4 -> -it.a.created
                    else -> it.due?.toEpochDay() ?: 0
                }}.thenComparator { l,r -> collator.compare(l.a.name,r.a.name) }.thenBy { it.a.id })
            }
    }
    LazyColumn(state=state,modifier=Modifier.fillMaxSize()) {
        if(groups.isEmpty()) item { Column(pad.padding(top=36.dp)){Heading("No matches");TextButton(onClick={choose(0);if(search)toggle()}){Text("Clear filters")}} }
        groups.forEach { (g,items) ->
            item("g$g") { Section(listOf("Overdue","Today","Upcoming","Tracking","No entries")[g],if(g==0) colors.error else green) }
            items(items,key={it.a.id}) { r ->
                Row(Modifier.animateItem().then(pad).heightIn(min=92.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable(onClickLabel="View "+r.a.name){open(r.a.id)}.padding(vertical=12.dp)) {
                        Text((if(r.a.pin)"Pinned · " else "")+r.a.name,fontSize=16.sp)
                        Text(elapsed(r.last,clock),fontSize=22.sp,lineHeight=28.sp,fontWeight=FontWeight.SemiBold)
                        if(r.a.every>0) Meta(r.status(today),if(g==0) colors.error else muted)
                        if(r.a.snooze>clock) Meta("Snoozed until "+stamp(r.a.snooze))
                    }
                    OutlinedIconButton(onClick={log(r.a)},modifier=Modifier.size(48.dp),border=BorderStroke(1.5.dp,green)){
                        Icon(Icons.Outlined.Check,"Log "+r.a.name+" now",tint=green)
                    }
                }
                HorizontalDivider(pad,color=colors.outlineVariant)
            }
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Welcome(add:(String)->Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap=(maxHeight*0.105f).coerceIn(16.dp,88.dp)
        Column(pad.fillMaxWidth().verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally) {
            Spacer(Modifier.height(gap))
            val ink=green
            val wash=colors.secondaryContainer
            val face=colors.surface
            Canvas(Modifier.size(156.dp,124.dp)) {
                val u=size.width/156
                fun p(x:Int,y:Int)=Offset(x*u,y*u)
                drawCircle(wash,57*u,p(76,62))
                drawCircle(face,42*u,p(76,61))
                drawCircle(ink,42*u,p(76,61),style=Stroke(3*u))
                fun line(x:Int,y:Int,a:Int,b:Int,width:Int=3)=drawLine(ink,p(x,y),p(a,b),width*u,StrokeCap.Round)
                line(76,29,76,32);line(44,61,47,61);line(105,61,108,61);line(76,90,76,93)
                line(76,41,76,61,4);line(76,61,89,69,4)
                drawCircle(ink,19*u,p(108,91));drawCircle(face,19*u,p(108,91),style=Stroke(3*u))
                drawLine(face,p(100,91),p(106,97),3*u,StrokeCap.Round);drawLine(face,p(106,97),p(116,85),3*u,StrokeCap.Round)
                line(18,32,18,44,2);line(12,38,24,38,2);line(135,18,135,26,2);line(131,22,139,22,2)
                drawCircle(Color(0xffcd8447),4*u,p(26,93))
            }
            Spacer(Modifier.height(22.dp))
            Text("What do you want\nto remember?",fontWeight=FontWeight.SemiBold,fontSize=28.sp,lineHeight=34.sp,letterSpacing=(-0.7).sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            Button(onClick={add("")},Modifier.heightIn(min=54.dp),contentPadding=PaddingValues(horizontal=24.dp,vertical=12.dp)){
                Icon(Icons.Outlined.Add,null);Spacer(Modifier.width(8.dp));Text("Add activity",fontSize=16.sp)
            }
            Spacer(Modifier.height(36.dp))
            Meta("Or start with a suggestion")
            Spacer(Modifier.height(10.dp))
            FlowRow(Modifier.widthIn(max=385.dp),horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally)) {
                listOf("Haircut" to Icons.Outlined.ContentCut,"Change bedsheets" to Icons.Outlined.Bed,"Water plants" to Icons.Outlined.Spa,"Bike service" to Icons.Outlined.DirectionsBike).forEach { (s,i) ->
                    OutlinedButton(onClick={add(s)},border=BorderStroke(1.dp,colors.outlineVariant),contentPadding=PaddingValues(horizontal=14.dp,vertical=10.dp)){
                        Icon(i,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(s,color=colors.onSurface)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
