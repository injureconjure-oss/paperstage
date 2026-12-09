package app.paper.score

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.paper.PaperApp
import app.paper.R
import app.paper.backgrounds.Collection
import app.paper.backgrounds.PaperBackground
import app.paper.media.ImageLoader
import java.io.File
import java.util.UUID

/** Фоны только для шаблона «Личная партитура». Отдельно от общей библиотеки бумаги. */
object ScoreBackgrounds {
    const val DEFAULT = "score_scribble"

    val all = listOf(
        PaperBackground("score_scribble", "Личная партитура", Collection.SCORE, R.drawable.bg_score_scribble, true, true),
        PaperBackground("score_bach", "Рукопись Баха", Collection.SCORE, R.drawable.bg_score_bach, false, true),
        PaperBackground("score_bach_inv", "Рукопись Баха · негатив", Collection.SCORE, R.drawable.bg_score_bach_inv, true, true),
        PaperBackground("score_cloud", "Облако точек", Collection.SCORE, R.drawable.bg_score_cloud, true, true),
        PaperBackground("score_blinds", "Жалюзи", Collection.SCORE, R.drawable.bg_score_blinds, true, true),
    )

    fun byId(id: String?) = all.firstOrNull { it.id == id }
}

/**
 * Настройки шаблона. Свой фон хранится как «scorefile:имя#часть»: часть 0 – верх картинки, 1 – середина, 2 – низ.
 * Партитура показывает только этот кусок картинки, остальное обрезается.
 */
object ScoreSettings {
    private const val KEY = "score_bg"

    fun bgId(app: PaperApp): String = app.prefs.getString(KEY, ScoreBackgrounds.DEFAULT) ?: ScoreBackgrounds.DEFAULT
    fun setBgId(app: PaperApp, id: String) { app.prefs.edit().putString(KEY, id).apply() }

    /** Затемнение фона и «стекло» под текстом для новых партитур (0..0.9). */
    fun dim(app: PaperApp): Float = app.prefs.getFloat("score_dim", 0f).coerceIn(0f, 0.9f)
    fun setDim(app: PaperApp, v: Float) { app.prefs.edit().putFloat("score_dim", v).apply() }
    fun panel(app: PaperApp): Float = app.prefs.getFloat("score_panel", 0f).coerceIn(0f, 0.9f)
    fun setPanel(app: PaperApp, v: Float) { app.prefs.edit().putFloat("score_panel", v).apply() }

    private fun dir(ctx: Context) = File(ctx.filesDir, "score_bg").apply { mkdirs() }
    fun file(ctx: Context, name: String) = File(dir(ctx), name)
    fun customNames(ctx: Context): List<String> =
        dir(ctx).listFiles()?.filter { it.extension == "jpg" }?.sortedByDescending { it.lastModified() }?.map { it.name } ?: emptyList()

    fun customId(name: String, part: Int) = "scorefile:$name#$part"
    fun nameOf(id: String) = id.removePrefix("scorefile:").substringBefore('#')
    fun partOf(id: String) = id.substringAfter('#', "1").toIntOrNull()?.coerceIn(0, 2) ?: 1

    /** Сохраняет свою картинку (до 1600 px, JPEG). Вызывать не в главном потоке. Возвращает имя файла или null. */
    fun importCustom(ctx: Context, uri: Uri): String? = try {
        val tmp = File(ctx.cacheDir, "sbg_${UUID.randomUUID()}")
        ctx.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
        val bmp = ImageLoader.decode(tmp, 1600)
        tmp.delete()
        if (bmp == null) null else {
            val name = "${UUID.randomUUID()}.jpg"
            file(ctx, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            name
        }
    } catch (e: Exception) { null }

    fun deleteCustom(ctx: Context, name: String) { runCatching { file(ctx, name).delete() } }
}
