package app.paper.thoughts

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.paper.MainActivity
import app.paper.PaperApp
import app.paper.core.theme.PaperTheme
import app.paper.database.SourceEntity
import app.paper.ui.thoughts.fmtTc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Быстрая мысль без открытия приложения: плитка в шторке или долгое нажатие на значок Sofi.
 * Если что-то играет, мысль сама получает песню и таймкод. Иначе её можно положить в недавний источник.
 */
class QuickThoughtActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PaperApp
        val settings = runBlocking { app.themeRepo.flow.first() }
        setContent {
            PaperTheme(settings, applySystemBars = false) {
                var text by remember { mutableStateOf("") }
                var np by remember { mutableStateOf<Playing?>(null) }
                var recent by remember { mutableStateOf<List<SourceEntity>>(emptyList()) }
                var choice by remember { mutableStateOf("") } // "np", id источника или "new"
                var newTitle by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                val focus = remember { FocusRequester() }

                LaunchedEffect(Unit) {
                    val p = withContext(Dispatchers.Default) { NowPlaying.current(app) }
                    np = p
                    recent = app.db.thoughts().recentSources(4)
                    choice = if (p != null) "np" else (recent.firstOrNull()?.id ?: "new")
                }
                LaunchedEffect(Unit) { try { focus.requestFocus() } catch (_: Exception) {} }

                fun save(open: Boolean = false) {
                    val t = text.trim()
                    if ((t.isEmpty() && !open) || busy) return
                    busy = true
                    val p = np
                    val ch = choice
                    val title = newTitle.trim()
                    scope.launch {
                        var noteId: String? = null
                        val ok = runCatching {
                            val tid = if (ch == "np" && p != null) {
                                val sid = ThoughtOps.sourceFor(app, p)
                                ThoughtOps.addToSource(app, sid, t, p.positionMs)
                            } else if (ch == "new") {
                                val now = System.currentTimeMillis()
                                val sid = UUID.randomUUID().toString()
                                app.db.thoughts().upsertSource(SourceEntity(sid, title.ifEmpty { "Без названия" }, "OTHER", now, now))
                                ThoughtOps.addToSource(app, sid, t, null)
                            } else {
                                ThoughtOps.addToSource(app, ch, t, ThoughtOps.stopwatch(app.prefs, ch))
                            }
                            if (open) {
                                val th = app.db.thoughts().thoughtById(tid)
                                if (th != null) noteId = ThoughtNotes.ensure(app, th)
                            }
                        }.isSuccess
                        val nid = noteId
                        if (ok && nid != null) {
                            startActivity(
                                Intent(this@QuickThoughtActivity, MainActivity::class.java).setAction("app.paper.LAUNCH")
                                    .putExtra("act", "OPEN").putExtra("noteId", nid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } else Toast.makeText(this@QuickThoughtActivity, if (ok) "Мысль сохранена" else "Не удалось сохранить", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }

                AlertDialog(
                    onDismissRequest = { if (!busy) finish() },
                    title = { Text("Мысль") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(text, { text = it }, placeholder = { Text("Что пришло в голову…") }, minLines = 2, maxLines = 6,
                                modifier = Modifier.fillMaxWidth().focusRequester(focus))
                            np?.let { p ->
                                FilterChip(selected = choice == "np", onClick = { choice = "np" },
                                    label = { Text("Играет: ${p.display} · ${fmtTc(p.positionMs)}", maxLines = 1, overflow = TextOverflow.Ellipsis) })
                            }
                            recent.forEach { s ->
                                FilterChip(selected = choice == s.id, onClick = { choice = s.id },
                                    label = { Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                            }
                            FilterChip(selected = choice == "new", onClick = { choice = "new" }, label = { Text("Новый источник") })
                            if (choice == "new") OutlinedTextField(newTitle, { newTitle = it }, label = { Text("Название (песня, фильм, книга)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    },
                    confirmButton = {
                        Row {
                            TextButton(enabled = !busy && choice.isNotEmpty(), onClick = { save(true) }) { Text("В заметку") }
                            TextButton(enabled = text.isNotBlank() && !busy && choice.isNotEmpty(), onClick = { save() }) { Text("Сохранить") }
                        }
                    },
                    dismissButton = { TextButton(enabled = !busy, onClick = { finish() }) { Text("Отмена") } }
                )
            }
        }
    }
}

class ThoughtTileService : TileService() {
    override fun onStartListening() {
        qsTile?.let { it.state = Tile.STATE_INACTIVE; it.label = "Мысль"; it.updateTile() }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        val i = Intent(this, QuickThoughtActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(i)
    }
}
