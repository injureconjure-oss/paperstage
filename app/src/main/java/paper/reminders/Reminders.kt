package app.paper.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import app.paper.PaperApp
import app.paper.database.ReminderEntity
import app.paper.widgets.WidgetIntents
import app.paper.widgets.async
import java.util.Calendar

object Reminders {
    private const val CH = "reminders"

    private fun pi(ctx: Context, id: String) = PendingIntent.getBroadcast(ctx, id.hashCode(),
        Intent(ctx, ReminderReceiver::class.java).setAction("app.paper.REMIND").putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun schedule(ctx: Context, r: ReminderEntity) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.fireAt, pi(ctx, r.id))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.fireAt, pi(ctx, r.id))
        } catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.fireAt, pi(ctx, r.id)) }
    }

    fun cancel(ctx: Context, id: String) { ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx, id)) }

    /** Next occurrence strictly after [now] for a repeating reminder, or null for a one-off one. */
    fun next(r: ReminderEntity, now: Long = System.currentTimeMillis()): Long? {
        val field = when (r.repeatMode) { "DAILY" -> Calendar.DAY_OF_YEAR; "WEEKLY" -> Calendar.WEEK_OF_YEAR; "MONTHLY" -> Calendar.MONTH; else -> return null }
        val c = Calendar.getInstance().apply { timeInMillis = r.fireAt }
        var guard = 0
        while (c.timeInMillis <= now && guard++ < 5000) c.add(field, 1)
        return c.timeInMillis
    }

    suspend fun rescheduleAll(ctx: Context) {
        val app = ctx.applicationContext as PaperApp
        val now = System.currentTimeMillis()
        app.db.org().allReminders().forEach { r ->
            if (r.fireAt > now) schedule(ctx, r)
            else {
                val n = next(r, now)
                if (n != null) { val u = r.copy(fireAt = n); app.db.org().upsertReminder(u); schedule(ctx, u) }
                else app.db.org().deleteReminder(r.id)
            }
        }
    }

    fun notify(ctx: Context, noteId: String, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Напоминания", NotificationManager.IMPORTANCE_HIGH))
        val n = NotificationCompat.Builder(ctx, CH).setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title.ifBlank { "Напоминание" }).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(WidgetIntents.launch(ctx, "OPEN", noteId)).setAutoCancel(true).build()
        try { nm.notify(noteId.hashCode(), n) } catch (_: SecurityException) { }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        async {
            val app = ctx.applicationContext as PaperApp
            val r = app.db.org().reminder(id) ?: return@async
            val note = app.db.notes().get(r.noteId)
            if (note != null && note.trashedAt == null)
                Reminders.notify(ctx, note.id, note.title, if (note.locked) "Защищённая заметка" else note.preview.ifBlank { "Откройте заметку" })
            val n = Reminders.next(r)
            if (n != null) { val u = r.copy(fireAt = n); app.db.org().upsertReminder(u); Reminders.schedule(ctx, u) }
            else app.db.org().deleteReminder(id)
            app.notes.onChanged?.invoke()
        }
    }
}

/** Re-arms alarms after a reboot, a time-zone change or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { async { Reminders.rescheduleAll(ctx) } }
}
