package app.paper

import android.app.Application
import android.content.SharedPreferences
import app.paper.core.theme.ThemeRepository
import app.paper.database.PaperDatabase
import app.paper.notes.NoteRepository
import app.paper.widgets.Widgets
import kotlinx.coroutines.flow.MutableStateFlow

/** act: NEW, AUDIO, PHOTO, CHECKLIST, OPEN (noteId) or DASH. Posted by widgets and consumed by the navigation. */
data class LaunchRequest(val action: String, val noteId: String?)

class PaperApp : Application() {
    val db by lazy { PaperDatabase.create(this) }
    val notes by lazy { NoteRepository(db, this).also { r -> r.onChanged = { Widgets.refreshAll(this) } } }
    suspend fun reminders() = app.paper.reminders.Reminders.rescheduleAll(this)
    val launch = MutableStateFlow<LaunchRequest?>(null)
    val themeRepo by lazy { ThemeRepository(this) }
    val prefs: SharedPreferences by lazy { getSharedPreferences("paper", MODE_PRIVATE) }
}
