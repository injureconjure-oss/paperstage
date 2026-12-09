package app.paper.thoughts

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import app.paper.PaperApp
import app.paper.database.SourceEntity
import app.paper.database.ThoughtEntity
import java.io.File
import java.util.UUID

/** Общие операции над мыслями: их используют и экран «Мысли», и быстрая запись из шторки. */
object ThoughtOps {
    suspend fun addToSource(
        app: PaperApp, sourceId: String, text: String, timeMs: Long?,
        label: String = "", photo: String? = null, noteId: String? = null
    ): String {
        val dao = app.db.thoughts()
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        dao.upsertThought(ThoughtEntity(id, sourceId, text, timeMs, label, now, photo, noteId))
        dao.touchSource(sourceId, now)
        return id
    }

    /** Источник для играющего трека: берём существующий с таким названием или создаём новый. */
    suspend fun sourceFor(app: PaperApp, p: Playing): String {
        val dao = app.db.thoughts()
        val existing = dao.sourceByTitle(p.display)
        if (existing != null) return existing.id
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        // длинное (больше 20 минут) считаем фильмом или лекцией, короткое – песней
        dao.upsertSource(SourceEntity(id, p.display, if (p.durationMs > 20 * 60_000L) "MOVIE" else "SONG", now, now))
        return id
    }

    /** Источник по названию: берём существующий или создаём песню с таким названием. */
    suspend fun sourceForTitle(app: PaperApp, title: String): String {
        val dao = app.db.thoughts()
        dao.sourceByTitle(title)?.let { return it.id }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        dao.upsertSource(SourceEntity(id, title, "SONG", now, now))
        return id
    }

    /** Секундомер источника из «Мыслей»: сколько на нём сейчас, или null, если он не запускался. */
    fun stopwatch(prefs: SharedPreferences, id: String): Long? {
        val off = prefs.getLong("sw_${id}_off", 0L)
        val start = prefs.getLong("sw_${id}_start", 0L)
        if (off <= 0L && start <= 0L) return null
        return off + if (start > 0L) System.currentTimeMillis() - start else 0L
    }

    fun photosDir(ctx: Context): File = File(ctx.filesDir, "thoughts").apply { mkdirs() }

    /** Копирует выбранную картинку в хранилище приложения. Вызывать не в главном потоке. */
    fun savePhoto(ctx: Context, uri: Uri): String? = try {
        val name = "t_${UUID.randomUUID()}.img"
        ctx.contentResolver.openInputStream(uri)!!.use { i -> File(photosDir(ctx), name).outputStream().use { o -> i.copyTo(o) } }
        name
    } catch (e: Exception) { null }

    fun deletePhoto(ctx: Context, name: String?) { if (name != null) runCatching { File(photosDir(ctx), name).delete() } }

    /** Ссылка на момент: для YouTube добавляется &t=83s, остальные открываются как есть. */
    fun linkAt(url: String, ms: Long?): String {
        if (ms == null || ms < 1000L) return url
        return runCatching {
            val u = Uri.parse(url)
            val h = u.host.orEmpty()
            if (h.contains("youtube") || h.contains("youtu.be")) {
                val b = u.buildUpon().clearQuery()
                u.queryParameterNames.filter { it != "t" }.forEach { n -> u.getQueryParameters(n).forEach { v -> b.appendQueryParameter(n, v) } }
                b.appendQueryParameter("t", "${ms / 1000}s").build().toString()
            } else url
        }.getOrDefault(url)
    }
}
