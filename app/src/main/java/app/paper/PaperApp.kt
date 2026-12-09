package app.paper

import android.app.Application
import android.content.SharedPreferences
import app.paper.core.theme.ThemeRepository
import app.paper.database.DbFactory
import app.paper.notes.NoteRepository
import app.paper.widgets.Widgets
import kotlinx.coroutines.flow.MutableStateFlow

/** act: NEW, AUDIO, PHOTO, CHECKLIST, OPEN (noteId) or DASH. Posted by widgets and consumed by the navigation. */
data class LaunchRequest(val action: String, val noteId: String?)

class PaperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // сохраняем текст падения, чтобы показать его при следующем запуске
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { java.io.File(filesDir, "last_crash.txt").writeText("${java.util.Date()}\n" + android.util.Log.getStackTraceString(e)) }
            old?.uncaughtException(t, e)
        }
        // библиотека стикеров: загрузка (и первое наполнение) в фоне
        kotlin.concurrent.thread { runCatching { app.paper.stickers.StickerStore.init(this) } }
        // обновляем расписание автокопии (раз в день), если она включена
        runCatching { if (app.paper.export.Backup.autoEnabled(this)) app.paper.export.Backup.setAuto(this, true) }
    }
    val db by lazy { DbFactory.create(this) }
    val notes by lazy { NoteRepository(db, this).also { r -> r.onChanged = { Widgets.refreshAll(this) } } }
    suspend fun reminders() = app.paper.reminders.Reminders.rescheduleAll(this)
    val launch = MutableStateFlow<LaunchRequest?>(null)
    val themeRepo by lazy { ThemeRepository(this) }
    val prefs: SharedPreferences by lazy { getSharedPreferences("paper", MODE_PRIVATE) }
    val ui by lazy { app.paper.ui.common.UiPrefs(prefs) }
    /** Раздел «Мысли» можно выключить: тогда вкладка скрыта и приложение выглядит как раньше. */
    val thoughtsOn by lazy { MutableStateFlow(prefs.getBoolean("thoughts_on", true)) }
    fun setThoughtsOn(v: Boolean) { prefs.edit().putBoolean("thoughts_on", v).apply(); thoughtsOn.value = v }
}
