package local.since

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

const val channel = "due"
private const val GROUP_KEY = "since_due_group"
private const val SUMMARY_ID = 100
private const val DUE_ID = 1
private const val UNDO_ID = 2

fun Context.manager(): NotificationManager = getSystemService(NotificationManager::class.java)

fun Context.ensureChannel() {
    val nm = manager()
    if (nm.getNotificationChannel(channel) == null) {
        nm.createNotificationChannel(
            NotificationChannel(channel, getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }
}

fun Context.allowed(): Boolean {
    ensureChannel()
    val nm = manager()
    val ch = nm.getNotificationChannel(channel)
    return nm.areNotificationsEnabled() && (ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE)
}

fun Store.cancelAllAlerts() = synchronized(this) {
    runCatching {
        WorkManager.getInstance(ctx).cancelAllWorkByTag("since")
        ctx.manager().cancelAll()
    }
    Unit
}

private fun Row.target(): Long? {
    if (!a.effectiveReminderActive() || a.delivered) return null
    val currentNow = now()
    // Suppress alerts if clock rolled back and latest entry appears in the future.
    if (last != null && last > currentNow) return null
    return due?.let { maxOf(if (a.snooze != 0L) a.snooze else reminderAt(it, a.time), last ?: Long.MIN_VALUE) }
}

private fun Store.updateGroupSummary() {
    val nm = ctx.manager()
    val activeDue = nm.activeNotifications.filter { it.id == DUE_ID }
    if (activeDue.size >= 2) {
        val open = PendingIntent.getActivity(
            ctx,
            SUMMARY_ID,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val summary = Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.mark)
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(ctx.getString(R.string.notif_group_summary, activeDue.size))
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        nm.notify(SUMMARY_ID, summary)
    } else {
        nm.cancel(SUMMARY_ID)
    }
}

fun Store.reconcile() = synchronized(this) {
    runCatching {
        val wm = WorkManager.getInstance(ctx)
        val nm = ctx.manager()
        val canPost = ctx.allowed()
        val currentEpoch = epoch()
        val currentNow = now()
        val all = rows().associateBy { it.a.id }
        val activeDue = nm.activeNotifications.filter { it.id == DUE_ID }.associateBy { it.tag }
        val activeUndo = nm.activeNotifications.filter { it.id == UNDO_ID }.associateBy { it.tag }

        // Remove notifications for deleted or epoch-mismatched trackers.
        activeDue.forEach { (tag, sbn) ->
            val storedEpoch = sbn.notification.extras.getString("epoch")
            if (tag == null || tag !in all || storedEpoch != currentEpoch) {
                nm.cancel(tag, DUE_ID)
            }
        }
        activeUndo.forEach { (tag, sbn) ->
            val storedEpoch = sbn.notification.extras.getString("epoch")
            if (tag == null || tag !in all || storedEpoch != currentEpoch) {
                nm.cancel(tag, UNDO_ID)
            }
        }

        val silentChildren = all.values.count { it.a.delivered && it.a.effectiveReminderActive() } >= 2

        for ((id, row) in all) {
            val a = row.a
            val work = "since-$id"
            val target = row.target()
            val visible = activeDue[id]
            val shouldCancelVisible = !canPost || !a.effectiveReminderActive() || !a.delivered || (row.last ?: 0L) > currentNow
            if (visible != null && shouldCancelVisible) {
                nm.cancel(id, DUE_ID)
            } else if (visible != null && (visible.notification.extras.getString("token") != a.token ||
                    visible.notification.extras.getBoolean("hidden", false) != prefs.getBoolean("private", false))
            ) {
                post(a, currentEpoch, silent = true, groupAlertSummary = silentChildren)
            }

            if (target == null || !canPost) {
                wm.cancelUniqueWork(work)
                continue
            }

            val request = OneTimeWorkRequest.Builder(DueWorker::class.java)
                .setInputData(workDataOf("id" to id, "token" to a.token, "epoch" to currentEpoch))
                .setInitialDelay((target - currentNow).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .addTag("since")
                .build()
            wm.enqueueUniqueWork(work, ExistingWorkPolicy.REPLACE, request)
        }
        updateGroupSummary()
    }.onFailure {
        android.util.Log.w("Since", "Reminder reconciliation pending")
    }
    Unit
}

private fun Store.post(
    a: Tracker,
    currentEpoch: String,
    undo: String? = null,
    silent: Boolean = false,
    groupAlertSummary: Boolean = false
) {
    ctx.ensureChannel()
    val hidden = prefs.getBoolean("private", false)
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun link(action: String): Uri =
        Uri.fromParts("since", "$currentEpoch/${a.id}/${a.token}/$action/${undo.orEmpty()}", null)

    val openIntent = Intent(ctx, MainActivity::class.java)
        .setData(link("open"))
        .putExtra("id", a.id)
    val open = PendingIntent.getActivity(ctx, 0, openIntent, flags)

    val b = Notification.Builder(ctx, channel)
        .setSmallIcon(R.drawable.mark)
        .setContentIntent(open)
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentTitle(if (hidden) ctx.getString(R.string.notif_hidden_title) else a.name)
        .setContentText(if (undo == null) ctx.getString(R.string.notif_due_text) else ctx.getString(R.string.notif_logged_text))

    if (undo == null) {
        b.setGroup(GROUP_KEY)
        if (groupAlertSummary || silent) {
            b.setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        }
    }

    b.extras.putString("token", a.token)
    b.extras.putString("epoch", currentEpoch)
    b.extras.putBoolean("hidden", hidden)

    fun action(label: String, actionKey: String) {
        val intent = Intent(ctx, AlertAction::class.java)
            .setData(link(actionKey))
            .setAction(actionKey)
            .putExtra("id", a.id)
            .putExtra("token", a.token)
            .putExtra("epoch", currentEpoch)
            .putExtra("req", undo)
        val item = Notification.Action.Builder(
            null as Icon?,
            label,
            PendingIntent.getBroadcast(ctx, 0, intent, flags)
        )
        if (Build.VERSION.SDK_INT >= 31) item.setAuthenticationRequired(true)
        b.addAction(item.build())
    }

    when {
        undo != null -> {
            action(ctx.getString(R.string.undo), "Undo")
            b.setTimeoutAfter(8_000L)
        }
        !hidden -> {
            action(ctx.getString(R.string.notif_action_done), "Done")
            action(ctx.getString(R.string.notif_action_snooze), "Snooze 1 hour")
        }
        else -> {
            b.addAction(Notification.Action.Builder(null as Icon?, ctx.getString(R.string.notif_action_open), open).build())
        }
    }

    ctx.manager().notify(a.id, if (undo == null) DUE_ID else UNDO_ID, b.build())
}

class DueWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val store = Store.get(applicationContext)
        return synchronized(store) {
            try {
                val expectedEpoch = inputData.getString("epoch") ?: return Result.success()
                val currentEpoch = store.epoch()
                if (expectedEpoch != currentEpoch) return Result.success()

                val id = inputData.getString("id") ?: return Result.success()
                val row = store.rows().find { it.a.id == id } ?: return Result.success()
                val a = row.a
                val due = row.target() ?: return Result.success()
                if (a.token != inputData.getString("token") || !store.ctx.allowed()) return Result.success()
                if (due > now()) {
                    store.reconcile()
                    return Result.success()
                }

                // Crash-safe check: do not double-post if already visible for this token & epoch.
                val nm = store.ctx.manager()
                val alreadyActive = nm.activeNotifications.any {
                    it.id == DUE_ID &&
                        it.tag == a.id &&
                        it.notification.extras.getString("token") == a.token &&
                        it.notification.extras.getString("epoch") == currentEpoch
                }
                val multipleActive = nm.activeNotifications.count { it.id == DUE_ID } >= 1
                if (!alreadyActive) {
                    store.post(a, currentEpoch, groupAlertSummary = multipleActive)
                }
                store.write {
                    updateTracker(a.copy(delivered = true))
                }
                store.updateGroupSummary()
                Result.success()
            } catch (_: Exception) {
                Result.retry()
            }
        }
    }
}

open class Refresh : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        thread {
            try {
                val store = Store.get(context)
                synchronized(store) {
                    try {
                        run action@{
                            if (this@Refresh is AlertAction) {
                                val kg = context.getSystemService(KeyguardManager::class.java)
                                if (kg?.isDeviceLocked == true) return@action

                                val currentEpoch = store.epoch()
                                val intentEpoch = intent.getStringExtra("epoch")
                                if (intentEpoch != currentEpoch) return@action

                                val id = intent.getStringExtra("id") ?: return@action
                                val a = store.readableDatabase.find(id) ?: return@action

                                if (intent.action == "Undo") {
                                    val req = intent.getStringExtra("req") ?: return@action
                                    store.undo(req)
                                    context.manager().cancel(id, UNDO_ID)
                                } else if (
                                    a.token == intent.getStringExtra("token") &&
                                    a.delivered &&
                                    a.effectiveReminderActive() &&
                                    !store.prefs.getBoolean("private", false)
                                ) {
                                    if (intent.action == "Done") {
                                        store.log(a, a.token, alert = true)
                                        context.manager().cancel(id, DUE_ID)
                                        store.post(a, currentEpoch, undo = a.token)
                                    } else if (intent.action == "Snooze 1 hour") {
                                        store.write {
                                            updateTracker(
                                                a.copy(
                                                    snooze = now() + 3_600_000L,
                                                    token = uuid(),
                                                    delivered = false,
                                                    rev = a.rev + 1
                                                )
                                            )
                                        }
                                        context.manager().cancel(id, DUE_ID)
                                    }
                                }
                            }
                        }
                    } finally {
                        store.reconcile()
                    }
                }
            } catch (_: Exception) {
                android.util.Log.w("Since", "Could not apply reminder action")
            } finally {
                pending.finish()
            }
        }
    }
}

class AlertAction : Refresh()
