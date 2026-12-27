package local.since

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import java.time.*

@Composable fun EntryLine(e:Entry,name:String,click:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel="Edit entry",onClick=click).then(pad).padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(name!="") Text(name,style=MaterialTheme.typography.titleMedium)
            Meta(stamp(e.at))
            if(e.note!="") Text(e.note,maxLines=2)
        }
        Icon(Icons.Outlined.Edit,null,tint=muted,modifier=Modifier.size(20.dp))
    }
    HorizontalDivider(pad,color=colors.outlineVariant)
}
@Composable fun Detail(row:Row,entries:List<Entry>,clock:Long,allowed:Boolean,store:Store,back:()->Unit,commit:Commit,log:()->Unit,go:(String)->Unit) {
    val a=row.a
    var archive by remember {mutableStateOf(false)}
    Header("Activity",back) {
        Symbol(Icons.Outlined.PushPin,if(a.pin)"Unpin" else "Pin") { commit(if(a.pin)"Unpinned" else "Pinned",{store.save(a.copy(pin=!a.pin),false,null)},{}) }
        Symbol(Icons.Outlined.Edit,"Edit activity"){go("edit")}
    }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Column(pad,verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Heading(a.name)
            if(a.pin) Meta("Pinned")
            Surface(color=colors.secondaryContainer,shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Text(elapsed(row.last,clock),style=MaterialTheme.typography.headlineMedium)
                    row.last?.let { Text(stamp(it)) } ?: Text("Use Log earlier to add a past entry.")
                }
            }
            if(a.every>0) {
                Text("Repeat after "+quantity(a.every.toLong(),a.unit.dropLast(1)))
                Meta(row.due?.let { "Next due · "+it.pretty()+" · "+row.status(clock.day()) } ?: row.status(clock.day()))
                a.first?.let { Meta("Initial due date · "+it.pretty()) }
                Meta(when {
                    !a.notifyMe -> "Reminders off"
                    !allowed -> "Reminders blocked by Android"
                    a.snooze>clock -> "Snoozed until "+stamp(a.snooze)
                    a.delivered -> "Reminder delivered"
                    else -> "Reminder requested · "+a.time
                })
            }
            FullButton("Log now",log)
            OutlinedButton(onClick={go("earlier")},modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)){Text("Log earlier")}
        }
        Section("Recent entries")
        entries.take(5).forEach { e -> EntryLine(e,""){go(e.id)} }
        TextButton(onClick={go("history")},modifier=pad){Text("View all history ("+row.count+")")}
        TextButton(onClick={archive=true},modifier=pad){Text("Archive activity",color=muted)}
    }
    if(archive) Confirm("Archive "+a.name+"?","History stays available. Reminders stop until you restore this activity.","Archive",{archive=false}) {
        archive=false;commit("Archived",{store.save(a.copy(archived=true),false,null)},back)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun History(rows:List<Row>,entries:List<Entry>,state:LazyListState,owner:String,from:String,to:String,limit:Int,
    change:(String,String,String)->Unit,more:()->Unit,open:(String)->Unit) {
    val names=remember(rows){rows.associate {it.a.id to (it.a.name+if(it.a.archived)" · Archived" else "")}}
    var menu by remember {mutableStateOf(false)}
    LazyColumn(state=state) {
        item {
            Column(pad.padding(top=16.dp)){
                Heading("History")
                Box {
                    TextButton(onClick={menu=true}){Text(names[owner] ?: "All activities");Icon(Icons.Outlined.ArrowDropDown,null)}
                    DropdownMenu(menu,{menu=false}) {
                        DropdownMenuItem({Text("All activities")},{menu=false;change("",from,to)})
                        names.toList().sortedBy {it.second}.forEach { (id,s) -> DropdownMenuItem({Text(s)},{menu=false;change(id,from,to)}) }
                    }
                }
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    PickDate(from,"From"){change(owner,it,to)}
                    PickDate(to,"To"){change(owner,from,it)}
                    if(from+to+owner!="") TextButton(onClick={change("","","")}){Text("Clear filters")}
                }
                if(entries.isEmpty()) Text(if(to!="" && from>to)"End date must follow start date." else "No entries yet",Modifier.padding(vertical=32.dp))
            }
        }
        entries.take(limit).groupBy {it.at.day()}.forEach { (date,items) ->
            item {Section(date.pretty())}
            items(items,key={it.id}) {e -> EntryLine(e,names[e.owner].orEmpty()){open(e.id)} }
        }
        if(entries.size>limit) item { TextButton(onClick=more,modifier=pad){Text("Load 50 more")} }
    }
}
@Composable fun Archived(rows:List<Row>,store:Store,back:()->Unit,commit:Commit) {
    Header("Archived activities",back)
    LazyColumn {
        if(rows.isEmpty()) item {Text("Nothing archived",pad)}
        items(rows,key={it.a.id}) {r ->
            val a=r.a
            var action by remember {mutableStateOf("")}
            Column(pad.padding(vertical=10.dp)){
                Text(a.name,style=MaterialTheme.typography.titleLarge)
                Meta(r.count.toString()+" entries · "+elapsed(r.last,now()))
                Row { TextButton(onClick={action="Restore"}){Text("Restore")};TextButton(onClick={action="Delete"}){Text("Delete",color=colors.error)} }
                if(action!="") {
                    val restore=action=="Restore"
                    Confirm(action+" "+a.name+"?",if(restore) r.status(LocalDate.now())+" · "+(r.due?.pretty() ?: "No due date") else "Permanently remove this activity and "+r.count+" entries?",action,{action=""}){
                        action=""
                        commit(if(restore)"Restored" else "Deleted",{if(restore) store.save(a.copy(archived=false),false,null) else store.purge(a)},{})
                    }
                }
            }
        }
    }
}
