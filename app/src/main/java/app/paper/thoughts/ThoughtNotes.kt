package app.paper.thoughts

import app.paper.PaperApp
import app.paper.capture.ClipFiles
import app.paper.database.AttachmentEntity
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.database.ThoughtEntity
import app.paper.editor.BT
import app.paper.ui.thoughts.fmtTc
import java.io.File
import java.util.UUID

/**
 * Мысль как полноценная заметка. Короткий стикер остаётся для быстрой записи, а по кнопке «В заметку» (или по тапу на стикер)
 * Sofi создаёт обычную заметку с названием «песня · таймкод», привязывает её к мысли и открывает в обычном редакторе:
 * там работают любой текст, списки, фото, видео, аудио, рисование и всё остальное, как в других заметках.
 */
object ThoughtNotes {
    /** id заметки этой мысли: берёт уже привязанную или создаёт новую. Вызывать из корутины. */
    suspend fun ensure(app: PaperApp, t: ThoughtEntity): String {
        t.noteId?.let { id -> if (app.db.notes().get(id) != null) return id }
        val dao = app.db.thoughts()
        val src = dao.sourceById(t.sourceId)
        val nid = build(app, src?.title.orEmpty(), t.text, t.timeMs, t.label, t.photo)
        dao.upsertThought(t.copy(noteId = nid))
        return nid
    }

    private suspend fun build(app: PaperApp, sourceTitle: String, text: String, timeMs: Long?, label: String, photo: String?): String {
        val now = System.currentTimeMillis()
        val nid = UUID.randomUUID().toString()
        val stamp = timeMs?.let { fmtTc(it) } ?: label.ifBlank { null }
        val title = listOfNotNull(sourceTitle.ifBlank { null }, stamp).joinToString(" · ")
            .ifBlank { text.lines().firstOrNull().orEmpty().take(40) }.ifBlank { "Мысль" }
        val list = ArrayList<BlockEntity>()
        fun add(type: String, t: String, att: String? = null) {
            list.add(BlockEntity(UUID.randomUUID().toString(), nid, list.size, type, t, "[]", att, false))
        }
        if (text.isNotBlank()) text.trim().lines().forEach { add(BT.PARAGRAPH, it) }
        var hasImage = false
        if (photo != null) {
            val f = File(ThoughtOps.photosDir(app), photo)
            if (f.exists()) runCatching {
                val m = ClipFiles.attach(app, nid, f, "Фото", "IMAGE", "image/jpeg", move = false)
                app.db.attachments().upsert(AttachmentEntity(m.id, nid, m.kind, m.name, m.mime, "attachments/$nid/${m.file}",
                    m.thumb?.let { "attachments/$nid/$it" }, m.size, m.durationMs, now))
                add(BT.IMAGE, "", m.id)
                hasImage = true
            }
        }
        add(BT.PARAGRAPH, "")
        app.notes.save(
            NoteEntity(id = nid, title = title, preview = text.trim().take(280), searchText = text.replace('\n', ' '),
                hasImages = hasImage, createdAt = now, updatedAt = now), list
        )
        runCatching { app.notes.addTag(nid, "мысль") }
        return nid
    }
}
