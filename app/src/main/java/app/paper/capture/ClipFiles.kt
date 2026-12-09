package app.paper.capture

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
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
}
