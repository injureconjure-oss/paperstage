package app.paper.capture

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import app.paper.PaperApp
import app.paper.database.AttachmentEntity
import app.paper.database.BlockEntity
import app.paper.editor.BT
import app.paper.media.AttachMeta
import app.paper.media.AttachmentStore
import app.paper.media.ImageLoader
import java.io.File
import java.util.UUID
import kotlin.math.max

/** Кладёт готовый файл (клип экрана, запись звука, картинку) во вложения заметки. Вызывать не в главном потоке. */
object ClipFiles {
    /** kind: IMAGE, VIDEO или AUDIO. Если move = true, исходный файл переносится, иначе копируется. */
    fun attach(ctx: Context, noteId: String, src: File, name: String, kind: String, mime: String, move: Boolean): AttachMeta {
        val id = UUID.randomUUID().toString()
        val ext = when (kind) { "VIDEO" -> "mp4"; "AUDIO" -> if (mime.contains("wav")) "wav" else "m4a"; else -> "jpg" }
        val out = File(AttachmentStore.dir(ctx, noteId), "$id.$ext")
        if (move) { if (!src.renameTo(out)) { src.copyTo(out, overwrite = true); src.delete() } } else src.copyTo(out, overwrite = true)
        var thumb: String? = null
        var dur = 0L
        when (kind) {
            "IMAGE" -> ImageLoader.decode(out, 720)?.let { bmp ->
                thumb = "${id}_t.jpg"
                File(AttachmentStore.dir(ctx, noteId), thumb!!).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            }
            "VIDEO", "AUDIO" -> {
                val mr = MediaMetadataRetriever()
                try {
                    mr.setDataSource(out.path)
                    dur = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (kind == "VIDEO") mr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { f ->
                        val s = 720f / max(f.width, f.height)
                        val b = if (s < 1f) Bitmap.createScaledBitmap(f, (f.width * s).toInt(), (f.height * s).toInt(), true) else f
                        thumb = "${id}_t.jpg"
                        File(AttachmentStore.dir(ctx, noteId), thumb!!).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    }
                } catch (_: Exception) { } finally { runCatching { mr.release() } }
            }
        }
        val m = AttachMeta(id, noteId, kind, name, mime, out.name, thumb, out.length(), dur)
        AttachmentStore.writeMeta(ctx, m)
        return m
    }

    /** Добавляет готовые клипы в уже существующую заметку (когда она не открыта в редакторе). Вызывать не в главном потоке. */
    suspend fun appendToNote(app: PaperApp, noteId: String, metas: List<AttachMeta>) {
        val now = System.currentTimeMillis()
        val (note, blocks) = app.notes.load(noteId)
        if (note == null) return
        val list = ArrayList<BlockEntity>(blocks)
        val last = list.lastOrNull()
        val lastBlank = last != null && last.type == BT.PARAGRAPH && last.text.isBlank() && last.attachmentId == null
        var at = if (lastBlank) list.size - 1 else list.size
        for (m in metas) {
            app.db.attachments().upsert(AttachmentEntity(m.id, noteId, m.kind, m.name, m.mime, "attachments/$noteId/${m.file}",
                m.thumb?.let { "attachments/$noteId/$it" }, m.size, m.durationMs, now))
            list.add(at, BlockEntity(UUID.randomUUID().toString(), noteId, 0, m.kind, if (m.kind == BT.AUDIO) m.name else "", "[]", m.id, false))
            at++
        }
        if (!lastBlank) list.add(BlockEntity(UUID.randomUUID().toString(), noteId, 0, BT.PARAGRAPH, "", "[]", null, false))
        val fixed = list.mapIndexed { i, b -> b.copy(position = i) }
        app.notes.save(
            note.copy(
                hasAudio = note.hasAudio || metas.any { it.kind == BT.AUDIO },
                hasVideo = note.hasVideo || metas.any { it.kind == BT.VIDEO },
                updatedAt = now
            ), fixed
        )
    }
}
