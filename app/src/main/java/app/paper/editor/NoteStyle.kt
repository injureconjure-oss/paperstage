package app.paper.editor

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import org.json.JSONObject

/** Per-note typography. Independent from the app interface theme. color == null means automatic (contrast-safe). */
data class NoteStyle(
    val font: String = "serif", val size: Float = 17f, val spacing: Float = 1.5f,
    val align: String = "start", val color: Long? = null, val decor: Boolean = true,
    /** Дополнительное затемнение (или осветление) фона-картинки, 0..0.9, чтобы текст читался. */
    val dim: Float = 0f,
    /** Непрозрачность «стекла» под текстом, 0..0.9. 0 = без подложки. */
    val panel: Float = 0f
) {
    fun family(): FontFamily = when (font) {
        "sans" -> FontFamily.SansSerif; "mono" -> FontFamily.Monospace; "hand" -> FontFamily.Cursive; else -> FontFamily.Serif
    }
    fun textAlign(): TextAlign = when (align) {
        "center" -> TextAlign.Center; "end" -> TextAlign.End; "justify" -> TextAlign.Justify; else -> TextAlign.Start
    }
}

val NOTE_FONTS = listOf("serif" to "Классический", "sans" to "Современный", "mono" to "Печатная машинка", "hand" to "Рукописный")

object NoteStyleJson {
    fun encode(s: NoteStyle): String = JSONObject().put("font", s.font).put("size", s.size.toDouble()).put("spacing", s.spacing.toDouble())
        .put("align", s.align).put("color", s.color ?: JSONObject.NULL).put("decor", s.decor)
        .put("dim", s.dim.toDouble()).put("panel", s.panel.toDouble()).toString()
    fun decode(j: String?): NoteStyle = try {
        if (j == null) NoteStyle() else JSONObject(j).let {
            NoteStyle(it.optString("font", "serif"), it.optDouble("size", 17.0).toFloat(), it.optDouble("spacing", 1.5).toFloat(),
                it.optString("align", "start"), if (it.isNull("color")) null else it.getLong("color"), it.optBoolean("decor", true),
                it.optDouble("dim", 0.0).toFloat().coerceIn(0f, 0.9f), it.optDouble("panel", 0.0).toFloat().coerceIn(0f, 0.9f))
        }
    } catch (e: Exception) { NoteStyle() }
}
