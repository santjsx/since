package local.since

import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.UUID

fun uuid() = UUID.randomUUID().toString()
fun Long.local(zone: ZoneId = ZoneId.systemDefault()) = Instant.ofEpochMilli(this).atZone(zone)
fun LocalDate.pretty(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
fun stamp(ms: Long) = ms.local().format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM))
fun Long.day() = local().toLocalDate()
fun now() = System.currentTimeMillis()

data class Tracker(
    val id:String = uuid(), val name:String = "", val created:Long = now(),
    val pin:Boolean = false, val archived:Boolean = false, val rev:Long = 0,
    val every:Int = 0, val unit:String = "days", val first:LocalDate? = null,
    val notifyMe:Boolean = false, val time:LocalTime = LocalTime.of(9,0),
    val token:String = uuid(), val delivered:Boolean = false, val snooze:Long = 0,
    val quick:Long = -1, val boot:Int = -1
) {
    fun due(last:Long?, zone:ZoneId = ZoneId.systemDefault()):LocalDate? {
        if(every == 0) return null
        val date = last?.local(zone)?.toLocalDate() ?: return first
        return when(unit) {
            "months" -> date.plusMonths(every.toLong())
            "weeks" -> date.plusWeeks(every.toLong())
            else -> date.plusDays(every.toLong())
        }
    }
    fun reset() = copy(delivered=false,snooze=0,token=uuid())
}
data class Entry(val owner:String, val at:Long, val note:String="", val id:String=uuid(),
    val zone:String=ZoneId.systemDefault().id, val offset:Int=at.local(ZoneId.of(zone)).offset.totalSeconds,
    val rev:Long=0)
data class Row(val a:Tracker, val last:Long?, val count:Int) {
    val due get() = a.due(last)
    fun group(today:LocalDate) = due?.let { it.compareTo(today).coerceIn(-1,1)+1 } ?: if(last==null) 4 else 3
    fun status(today:LocalDate):String {
        val d=due ?: return if(a.every>0) "Starts after your first log" else ""
        val n=ChronoUnit.DAYS.between(today,d)
        return when {
            n<0 -> "Overdue by "+quantity(-n,"day")
            n==0L -> "Due today"
            n==1L -> "Due tomorrow"
            else -> "Due "+d.pretty()
        }
    }
}
fun quantity(n:Long, unit:String) = "$n $unit"+if(n==1L) "" else "s"
fun elapsed(last:Long?, clock:Long):String {
    last ?: return "Never logged"
    val ms=clock-last
    val days=ChronoUnit.DAYS.between(last.day(),clock.day())
    return when {
        ms<0 -> stamp(last)+" · Check device time"
        ms<60000 -> "Just now"
        days==1L -> "Yesterday"
        days>1 -> "$days days ago"+if(days>=30) " · "+last.day().pretty() else ""
        ms<3600000 -> quantity(ms/60000,"minute")+" ago"
        else -> quantity(ms/3600000,"hour")+" ago"
    }
}
fun reminderAt(date:LocalDate, time:LocalTime, zone:ZoneId=ZoneId.systemDefault()):Long {
    val local=date.atTime(time)
    val change=zone.rules.getTransition(local)
    return (if(change?.isGap==true) change.instant else local.atZone(zone).toInstant()).toEpochMilli()
}
val limits=mapOf("days" to 3650,"weeks" to 520,"months" to 120)
