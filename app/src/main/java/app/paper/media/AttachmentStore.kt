package app.paper.media

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import android.webkit.MimeTypeMap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.max

/** kind is one of IMAGE, VIDEO, AUDIO, FILE (same strings as editor block types). */
data class AttachMeta(
    val id: String, val noteId: String, val kind: String, val name: String, val mime: String,
    val file: String, val thumb: String?, val size: Long, val durationMs: Long
)

object AttachmentStore {
    fun dir(ctx: Context, noteId: String) = File(ctx.filesDir, "attachments/$noteId").apply { mkdirs() }
    fun file(ctx: Context, m: AttachMeta) = File(dir(ctx, m.noteId), m.file)
    fun thumbFile(ctx: Context, m: AttachMeta) = m.thumb?.let { File(dir(ctx, m.noteId), it) }

    fun writeMeta(ctx: Context, m: AttachMeta) {
        val o = JSONObject().put("id", m.id).put("noteId", m.noteId).put("kind", m.kind).put("name", m.name).put("mime", m.mime)
            .put("file", m.file).put("thumb", m.thumb ?: JSONObject.NULL).put("size", m.size).put("dur", m.durationMs)
        val f = File(dir(ctx, m.noteId), "${m.id}.meta"); val t = File(f.path + ".tmp")
        t.writeText(o.toString()); t.renameTo(f)
    }

    fun readMeta(ctx: Context, noteId: String, id: String): AttachMeta? = try {
        val o = JSONObject(File(dir(ctx, noteId), "$id.meta").readText())
        AttachMeta(o.getString("id"), o.getString("noteId"), o.getString("kind"), o.getString("name"), o.getString("mime"),
            o.getString("file"), if (o.isNull("thumb")) null else o.getString("thumb"), o.getLong("size"), o.getLong("dur"))
    } catch (e: Exception) { null }

    /** Saves a user photo as a note background (max 1600px, JPEG). Returns the file name or null. */
    fun importBackground(ctx: Context, noteId: String, uri: Uri): String? = try {
        val tmp = File(ctx.cacheDir, "bg_${UUID.randomUUID()}")
        ctx.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
        val bmp = ImageLoader.decode(tmp, 1600)
        tmp.delete()
        if (bmp == null) null else {
            val name = "bg_${UUID.randomUUID()}.jpg"
            File(dir(ctx, noteId), name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            name
        }
    } catch (e: Exception) { null }

    /** Copies the picked/captured content into app storage at original quality. Call off the main thread. */
    private val audioExt = setOf("mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav", "wma", "amr", "mka")

    fun importUri(ctx: Context, noteId: String, uri: Uri): AttachMeta {
        val r = ctx.contentResolver
        val mime = r.getType(uri) ?: "application/octet-stream"
        var name = "file"
        r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) ?: name }
        val ext = name.substringAfterLast('.', "").lowercase().ifEmpty { MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin" }
        val id = UUID.randomUUID().toString()
        val out = File(dir(ctx, noteId), "$id.$ext")
        r.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        val kind = when { mime.startsWith("image/") -> "IMAGE"; mime.startsWith("video/") -> "VIDEO"; mime.startsWith("audio/") || ext in audioExt -> "AUDIO"; else -> "FILE" }
        var thumb: String? = null; var dur = 0L
        when (kind) {
            "IMAGE" -> ImageLoader.decode(out, 720)?.let { bmp ->
                thumb = "${id}_t.jpg"
                File(dir(ctx, noteId), thumb!!).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            }
            "VIDEO", "AUDIO" -> {
                val mr = MediaMetadataRetriever()
                try {
                    mr.setDataSource(out.path)
                    dur = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (kind == "VIDEO") mr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { f ->
                        val s = 720f / max(f.width, f.height); val b = if (s < 1f) Bitmap.createScaledBitmap(f, (f.width * s).toInt(), (f.height * s).toInt(), true) else f
                        thumb = "${id}_t.jpg"
                        File(dir(ctx, noteId), thumb!!).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    }
                } catch (_: Exception) { } finally { mr.release() }
            }
        }
        val m = AttachMeta(id, noteId, kind, name, mime, out.name, thumb, out.length(), dur)
        writeMeta(ctx, m); return m
    }
}

object ImageLoader {
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    suspend fun load(f: File, maxPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = "${f.path}:${f.lastModified()}:$maxPx"
        cache.get(key) ?: decode(f, maxPx)?.asImageBitmap()?.also { cache.put(key, it) }
    }

    /** Down-sampled decode with EXIF rotation applied. */
    fun decode(f: File, maxPx: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) null else {
            var s = 1
            while (max(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
            val deg = when (ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
            }
            if (bmp != null && deg != 0f) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true) else bmp
        }
    } catch (e: Throwable) { null }
}
