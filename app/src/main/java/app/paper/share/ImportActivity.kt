package app.paper.share

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import app.paper.MainActivity
import app.paper.PaperApp
import app.paper.core.theme.PaperTheme
import app.paper.database.AttachmentEntity
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.editor.BT
import app.paper.editor.LinkData
import app.paper.media.AttachMeta
import app.paper.media.AttachmentStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * «Поделиться» из AIMP, галереи, проводника и любых других приложений: файлы (музыка, видео, картинки, GIF, документы)
 * сразу попадают в НОВУЮ заметку, и Sofi открывает её. Без лишних вопросов.
 */
class ImportActivity : ComponentActivity() {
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
        val settings = runBlocking { app.themeRepo.flow.first() }

        setContent {
            PaperTheme(settings, applySystemBars = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(horizontal = 28.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text("Создаю заметку…", color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            LaunchedEffect(Unit) {
                val id = withContext(Dispatchers.IO) { runCatching { ImportSaver.create(app, text, subject, uris) }.getOrNull() }
                if (id != null) {
                    startActivity(
                        Intent(this@ImportActivity, MainActivity::class.java).setAction("app.paper.LAUNCH")
                            .putExtra("act", "OPEN").putExtra("noteId", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } else Toast.makeText(this@ImportActivity, "Не удалось создать заметку", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }
}

object ImportSaver {
    private val urlRegex = Regex("https?://\\S+")

    private fun audioTitle(ctx: Context, m: AttachMeta): String? {
        val mr = MediaMetadataRetriever()
        return try {
            mr.setDataSource(AttachmentStore.file(ctx, m).path)
            val t = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
            val a = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
            when { t.isNotEmpty() && a.isNotEmpty() -> "$a — $t"; t.isNotEmpty() -> t; else -> null }
        } catch (e: Exception) { null } finally { mr.release() }
    }

    /** Создаёт новую заметку с файлами (и текстом или ссылкой, если они пришли вместе). Вызывать не в главном потоке. */
    suspend fun create(app: PaperApp, text: String, subject: String, uris: List<Uri>): String {
        val now = System.currentTimeMillis()
        val nid = UUID.randomUUID().toString()
        val list = ArrayList<BlockEntity>()
        fun add(type: String, t: String, att: String? = null) {
            list.add(BlockEntity(UUID.randomUUID().toString(), nid, list.size, type, t, "[]", att, false))
        }
        if (text.isNotEmpty()) {
            val url = urlRegex.find(text)?.value
            if (url != null) {
                val rest = text.replace(url, "").lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
                add(BT.LINK, LinkData(subject.ifBlank { rest }.take(100), url).encode())
            } else add(BT.PARAGRAPH, text)
        }
        val metas = ArrayList<AttachMeta>()
        for (u in uris) {
            val m = AttachmentStore.importUri(app, nid, u)
            app.db.attachments().upsert(AttachmentEntity(m.id, nid, m.kind, m.name, m.mime, "attachments/$nid/${m.file}",
                m.thumb?.let { "attachments/$nid/$it" }, m.size, m.durationMs, now))
            add(m.kind, if (m.kind == BT.AUDIO || m.kind == BT.FILE) m.name else "", m.id)
            metas.add(m)
        }
        add(BT.PARAGRAPH, "")

        var title = subject
        if (title.isBlank() && metas.isNotEmpty()) {
            val f = metas.first()
            title = (if (f.kind == BT.AUDIO) audioTitle(app, f) else null) ?: f.name.substringBeforeLast('.')
            if (metas.size > 1) title += " (+${metas.size - 1})"
        }
        if (title.isBlank()) title = text.lines().firstOrNull().orEmpty().take(60)

        val names = metas.joinToString("\n") { it.name }
        val note = NoteEntity(
            id = nid, title = title,
            preview = (if (text.isNotEmpty() && urlRegex.find(text) == null) text else names).take(280),
            searchText = list.filter { (it.type in BT.TEXT || it.type in BT.MEDIA || it.type == BT.LINK) && it.text.isNotBlank() }.joinToString("\n") { it.text.replace('\n', ' ') },
            hasImages = list.any { it.type == BT.IMAGE }, hasVideo = list.any { it.type == BT.VIDEO }, hasAudio = list.any { it.type == BT.AUDIO },
            createdAt = now, updatedAt = now
        )
        app.notes.save(note, list)
        return nid
    }
}
