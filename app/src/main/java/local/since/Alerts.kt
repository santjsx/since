package local.since

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

const val channel="due"
fun Context.manager() = getSystemService(NotificationManager::class.java)
fun Context.allowed():Boolean {
    val nm=manager()
    nm.createNotificationChannel(NotificationChannel(channel,"Activity reminders",NotificationManager.IMPORTANCE_DEFAULT))
    return nm.areNotificationsEnabled() && nm.getNotificationChannel(channel).importance!=NotificationManager.IMPORTANCE_NONE
}
private fun Row.target():Long? {
    if(a.archived || !a.notifyMe || a.delivered) return null
    return due?.let { maxOf(if(a.snooze!=0L) a.snooze else reminderAt(it,a.time),last ?: Long.MIN_VALUE) }
}
fun Store.reconcile() = synchronized(this) {
    runCatching {
        val wm=WorkManager.getInstance(ctx)
        val nm=ctx.manager()
        val canPost=ctx.allowed()
        val all=rows().associateBy { it.a.id }
        val active=nm.activeNotifications.filter { it.id==1 }.associateBy { it.tag }
        active.keys.filter { it !in all }.forEach { nm.cancel(it,1) }
        for((id,row) in all) {
            val a=row.a
            val work="since-$id"
            val target=row.target()
            val visible=active[id]
            if(visible!=null && (!canPost || a.archived || !a.notifyMe || !a.delivered || (row.last ?: 0)>now())) nm.cancel(id,1)
            else if(visible!=null && visible.notification.extras.getString("token")!=a.token) post(a)
            if(target==null || !canPost) {
                if(a.notifyMe || visible!=null) wm.cancelUniqueWork(work)
                continue
            }
            val request=OneTimeWorkRequest.Builder(DueWorker::class.java)
                .setInputData(workDataOf("id" to id,"token" to a.token))
                .setInitialDelay((target-now()).coerceAtLeast(0),TimeUnit.MILLISECONDS)
                .addTag("since").build()
            wm.enqueueUniqueWork(work,ExistingWorkPolicy.REPLACE,request)
        }
    }.onFailure { android.util.Log.w("Since","Reminder reconciliation pending") }
    Unit
}
private fun Store.post(a:Tracker,undo:String?=null) {
    val hidden=prefs.getBoolean("private",false)
    val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    fun link(action:String)=Uri.fromParts("since",a.id+"/"+a.token+"/"+action+"/"+undo,null)
    val open=PendingIntent.getActivity(ctx,0,Intent(ctx,MainActivity::class.java).setData(link("open")).putExtra("id",a.id),flags)
    val b=Notification.Builder(ctx,channel).setSmallIcon(R.drawable.mark)
        .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentTitle(if(hidden) "An activity is due" else a.name)
        .setContentText(if(undo==null) "Due now" else "Logged")
    b.extras.putString("token",a.token)
    fun action(label:String) {
        val intent=Intent(ctx,AlertAction::class.java).setData(link(label)).setAction(label)
            .putExtra("id",a.id).putExtra("token",a.token).putExtra("req",undo)
        val item=Notification.Action.Builder(null as android.graphics.drawable.Icon?,label,PendingIntent.getBroadcast(ctx,0,intent,flags))
        if(Build.VERSION.SDK_INT>=31) item.setAuthenticationRequired(true)
        b.addAction(item.build())
    }
    if(undo!=null) { action("Undo"); b.setTimeoutAfter(8000) }
    else if(!hidden) { action("Done"); action("Snooze 1 hour") }
    else b.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,"Open",open).build())
    ctx.manager().notify(a.id,if(undo==null) 1 else 2,b.build())
}
class DueWorker(c:Context,p:WorkerParameters):Worker(c,p) {
    override fun doWork():Result {
        val store=Store.get(applicationContext)
        return synchronized(store) {
            try {
                val row=store.rows().find { it.a.id==inputData.getString("id") } ?: return Result.success()
                val a=row.a
                val due=row.target() ?: return Result.success()
                if(a.token!=inputData.getString("token") || !store.ctx.allowed()) return Result.success()
                if(due>now()) { store.reconcile(); return Result.success() }
                store.post(a)
                store.write { updateTracker(a.copy(delivered=true)) }
                Result.success()
            } catch(_:Exception) { Result.retry() }
        }
    }
}
open class Refresh:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val pending=goAsync()
        thread {
            try {
                val store=Store.get(context)
                synchronized(store) {
                    if(this@Refresh is AlertAction) {
                        if(context.getSystemService(KeyguardManager::class.java).isDeviceLocked) return@synchronized
                        val id=intent.getStringExtra("id") ?: return@synchronized
                        val a=store.readableDatabase.find(id) ?: return@synchronized
                        if(intent.action=="Undo") {
                            store.undo(intent.getStringExtra("req")!!)
                            context.manager().cancel(id,2)
                        } else if(a.token==intent.getStringExtra("token") && a.delivered && !a.archived && a.notifyMe && !store.prefs.getBoolean("private",false)) {
                            if(intent.action=="Done") {
                                store.log(a,a.token,alert=true)
                                store.post(a,a.token)
                            } else store.write { updateTracker(a.copy(snooze=now()+3600000,token=uuid(),delivered=false,rev=a.rev+1)) }
                        }
                    }
                    store.reconcile()
                }
            } catch(_:Exception) { android.util.Log.w("Since","Could not apply reminder action") }
            finally { pending.finish() }
        }
    }
}
class AlertAction:Refresh()
