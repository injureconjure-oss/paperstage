package app.paper.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import app.paper.PaperApp
import app.paper.core.theme.PaperTheme
import app.paper.database.AttachmentEntity
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.editor.BT
import app.paper.editor.LinkData
import app.paper.media.AttachmentStore
import app.paper.templates.Templates
import app.paper.ui.links.Stores
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.UUID

private data class Dest(val key: String, val title: String, val hint: String, val icon: ImageVector, val folder: List<String>, val noteTitle: String)

private val dests = listOf(
    Dest("shazam", "Шазам", "Музыка › Шазам", Icons.Outlined.MusicNote, listOf("Музыка", "Шазам"), "Шазам"),
    Dest("spotify", "Спотифай", "Музыка › Спотифай", Icons.Outlined.Headphones, listOf("Музыка", "Спотифай"), "Спотифай"),
    Dest("wish", "Желаемое", "Покупки › Желаемое", Icons.Outlined.Favorite, listOf("Покупки", "Желаемое"), "Хочу: из других приложений"),
    Dest("read", "Что почитать", "Книги и фильмы › Что почитать", Icons.Outlined.MenuBook, listOf("Книги и фильмы", "Что почитать"), "Что почитать"),
    Dest("watch", "Что посмотреть", "Книги и фильмы › Что посмотреть", Icons.Outlined.Movie, listOf("Книги и фильмы", "Что посмотреть"), "Что посмотреть"),
    Dest("inbox", "Входящие", "Папка «Входящие»", Icons.Outlined.Inbox, listOf("Входящие"), "Из других приложений"),
)

private val urlRegex = Regex("https?://\\S+")

/**
 * «Поделиться» из любого приложения (Shazam, Spotify, магазины, браузер): ссылка или скриншот
 * добавляется в одну заметку выбранного раздела. Это не плодит отдельных заметок на каждый скриншот.
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PaperApp
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList<Uri>()
            else -> emptyList<Uri>()
        }
        if (text.isEmpty() && uris.isEmpty()) { finish(); return }

        val url = urlRegex.find(text)?.value
        val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
        val store = Stores.of(host)
        val guess = when {
            url == null -> null
            store == "Spotify" -> "spotify"
            store == "Shazam" -> "shazam"
            Stores.isShop(store) -> "wish"
            store == "Кинопоиск" || store == "IMDb" || store == "YouTube" -> "watch"
            store == "Литрес" || store == "Лабиринт" || store == "Goodreads" -> "read"
            else -> null
        }
        val ordered = dests.sortedBy { if (it.key == guess) 0 else 1 }
        val summary = when {
            text.isNotEmpty() && uris.isNotEmpty() -> "$text\n+ изображений: ${uris.size}"
            text.isNotEmpty() -> text
            uris.size == 1 -> "Изображение или файл"
            else -> "Файлов: ${uris.size}"
        }
        val settings = runBlocking { app.themeRepo.flow.first() }

        setContent {
            PaperTheme(settings, applySystemBars = false) {
                val scope = rememberCoroutineScope()
                var busy by remember { mutableStateOf(false) }
                AlertDialog(
                    onDismissRequest = { if (!busy) finish() },
                    title = { Text("Сохранить в Sofi") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(summary, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            ordered.forEach { d ->
                                ListItem(
                                    headlineContent = { Text(d.title) }, supportingContent = { Text(d.hint) },
                                    leadingContent = { Icon(d.icon, null) },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    modifier = Modifier.clickable(enabled = !busy) {
                                        busy = true
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) { runCatching { ShareSaver.save(app, d.folder, d.noteTitle, text, subject, uris) }.isSuccess }
                                            Toast.makeText(this@ShareActivity, if (ok) "Добавлено: ${d.title}" else "Не удалось сохранить", Toast.LENGTH_LONG).show()
                                            finish()
                                        }
                                    }
                                )
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = { TextButton(enabled = !busy, onClick = { finish() }) { Text("Отмена") } }
                )
            }
        }
    }
}

object ShareSaver {
    suspend fun save(app: PaperApp, folder: List<String>, noteTitle: String, text: String, subject: String, uris: List<Uri>) {
        val folderId = Templates.ensureFolder(app, folder)!!
        val existing = app.db.notes().inFolder(folderId).firstOrNull { it.title == noteTitle }
        val noteId = existing?.id ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val base = existing ?: NoteEntity(id = noteId, title = noteTitle, folderId = folderId, createdAt = now, updatedAt = now)

        val list = ArrayList<BlockEntity>()
        if (existing != null) list.addAll(app.db.blocks().forNote(noteId))
        // убираем пустые абзацы в конце, чтобы новое встало сразу после последнего содержимого
        while (list.isNotEmpty() && list.last().type == BT.PARAGRAPH && list.last().text.isBlank()) list.removeAt(list.size - 1)
        fun add(type: String, t: String, att: String? = null) {
            list.add(BlockEntity(UUID.randomUUID().toString(), noteId, list.size, type, t, "[]", att, false))
        }
        if (list.isEmpty()) add(BT.HEADING, noteTitle)

        if (text.isNotEmpty()) {
            val url = urlRegex.find(text)?.value
            if (url != null) {
                val rest = text.replace(url, "").lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
                add(BT.LINK, LinkData(subject.ifBlank { rest }.take(100), url).encode())
            } else add(BT.PARAGRAPH, text)
        }
        for (u in uris) {
            val m = AttachmentStore.importUri(app, noteId, u)
            app.db.attachments().upsert(AttachmentEntity(m.id, noteId, m.kind, m.name, m.mime, "attachments/$noteId/${m.file}",
                m.thumb?.let { "attachments/$noteId/$it" }, m.size, m.durationMs, now))
            add(m.kind, if (m.kind == BT.AUDIO || m.kind == BT.FILE) m.name else "", m.id)
        }
        add(BT.PARAGRAPH, "")

        val texts = list.filter { it.type in BT.TEXT && it.text.isNotBlank() }.map { it.text }
        val note = base.copy(
            preview = texts.take(5).joinToString("\n").take(280),
            searchText = list.filter { (it.type in BT.TEXT || it.type in BT.MEDIA || it.type == BT.LINK) && it.text.isNotBlank() }.joinToString("\n") { it.text.replace('\n', ' ') },
            hasImages = list.any { it.type == BT.IMAGE || it.type == BT.DRAWING },
            hasVideo = list.any { it.type == BT.VIDEO }, hasAudio = list.any { it.type == BT.AUDIO },
            hasChecklist = list.any { it.type == BT.CHECK },
            openTasks = list.count { it.type == BT.CHECK && !it.checked && it.text.isNotBlank() },
            updatedAt = now, trashedAt = null
        )
        app.notes.save(note, list)
    }
}
