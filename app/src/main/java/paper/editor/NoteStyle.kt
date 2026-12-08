package app.paper.editor

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import org.json.JSONObject

/** Per-note typography. Independent from the app interface theme. color == null means automatic (contrast-safe). */
data class NoteStyle(
    val font: String = "serif", val size: Float = 17f, val spacing: Float = 1.5f,
    val align: String = "start", val color: Long? = null, val decor: Boolean = true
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
        .put("align", s.align).put("color", s.color ?: JSONObject.NULL).put("decor", s.decor).toString()
    fun decode(j: String?): NoteStyle = try {
        if (j == null) NoteStyle() else JSONObject(j).let {
            NoteStyle(it.optString("font", "serif"), it.optDouble("size", 17.0).toFloat(), it.optDouble("spacing", 1.5).toFloat(),
                it.optString("align", "start"), if (it.isNull("color")) null else it.getLong("color"), it.optBoolean("decor", true))
        }
    } catch (e: Exception) { NoteStyle() }
}
