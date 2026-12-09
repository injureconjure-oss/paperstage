package app.paper.editor

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import org.json.JSONArray
import org.json.JSONObject

/** Наклейка, поставленная на заметку. x — центр в долях ширины, y — центр в dp от начала заметки, size — ширина в dp, rot — градусы. */
data class PlacedSticker(val id: String, val stickerId: String, val x: Float, val y: Float, val size: Float, val rot: Float = 0f)

/** Per-note typography. Independent from the app interface theme. color == null means automatic (contrast-safe). */
data class NoteStyle(
    val font: String = "serif", val size: Float = 17f, val spacing: Float = 1.5f,
    val align: String = "start", val color: Long? = null, val decor: Boolean = true,
    /** Дополнительное затемнение (или осветление) фона-картинки, 0..0.9, чтобы текст читался. */
    val dim: Float = 0f,
    /** Непрозрачность «стекла» под текстом, 0..0.9. 0 = без подложки. */
    val panel: Float = 0f,
    /** Наклейки на заметке. Хранятся отдельно от шрифта и фона и не сбрасываются при смене вида. */
    val stickers: List<PlacedSticker> = emptyList(),
    /** Стикер — внешнее оформление карточки заметки (на главном экране). */
    val frame: String? = null,
    /** Стикер — внутренний фон заметки. Не зависит от «декоративного фона», типа и вида заметки. */
    val innerBg: String? = null,
    /** "fit" — целиком, "fill" — заполнить экран (без искажения пропорций). */
    val innerFit: String = "fit",
    val innerAlpha: Float = 1f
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
    fun encode(s: NoteStyle): String {
        val st = JSONArray()
        s.stickers.forEach { p ->
            st.put(JSONObject().put("id", p.id).put("sid", p.stickerId).put("x", p.x.toDouble()).put("y", p.y.toDouble())
                .put("size", p.size.toDouble()).put("rot", p.rot.toDouble()))
        }
        return JSONObject().put("font", s.font).put("size", s.size.toDouble()).put("spacing", s.spacing.toDouble())
            .put("align", s.align).put("color", s.color ?: JSONObject.NULL).put("decor", s.decor)
            .put("dim", s.dim.toDouble()).put("panel", s.panel.toDouble())
            .put("stickers", st).put("frame", s.frame ?: JSONObject.NULL).put("innerBg", s.innerBg ?: JSONObject.NULL)
            .put("innerFit", s.innerFit).put("innerAlpha", s.innerAlpha.toDouble()).toString()
    }
    fun decode(j: String?): NoteStyle = try {
        if (j == null) NoteStyle() else JSONObject(j).let {
            val arr = it.optJSONArray("stickers")
            val list = ArrayList<PlacedSticker>()
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(PlacedSticker(o.optString("id"), o.optString("sid"), o.optDouble("x", 0.5).toFloat(), o.optDouble("y", 200.0).toFloat(),
                    o.optDouble("size", 110.0).toFloat(), o.optDouble("rot", 0.0).toFloat()))
            }
            NoteStyle(it.optString("font", "serif"), it.optDouble("size", 17.0).toFloat(), it.optDouble("spacing", 1.5).toFloat(),
                it.optString("align", "start"), if (it.isNull("color")) null else it.getLong("color"), it.optBoolean("decor", true),
                it.optDouble("dim", 0.0).toFloat().coerceIn(0f, 0.9f), it.optDouble("panel", 0.0).toFloat().coerceIn(0f, 0.9f),
                list, if (it.isNull("frame")) null else it.optString("frame").ifEmpty { null },
                if (it.isNull("innerBg")) null else it.optString("innerBg").ifEmpty { null },
                it.optString("innerFit", "fit"), it.optDouble("innerAlpha", 1.0).toFloat().coerceIn(0.1f, 1f))
        }
    } catch (e: Exception) { NoteStyle() }

    /** Список наклеек отдельно от стиля заметки (стикеры на странице «Заметки»). */
    fun encodeStickers(list: List<PlacedSticker>): String {
        val st = JSONArray()
        list.forEach { p ->
            st.put(JSONObject().put("id", p.id).put("sid", p.stickerId).put("x", p.x.toDouble()).put("y", p.y.toDouble())
                .put("size", p.size.toDouble()).put("rot", p.rot.toDouble()))
        }
        return st.toString()
    }
    fun decodeStickers(j: String?): List<PlacedSticker> = try {
        val arr = JSONArray(j ?: "[]")
        val out = ArrayList<PlacedSticker>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(PlacedSticker(o.optString("id"), o.optString("sid"), o.optDouble("x", 0.5).toFloat(), o.optDouble("y", 200.0).toFloat(),
                o.optDouble("size", 110.0).toFloat(), o.optDouble("rot", 0.0).toFloat()))
        }
        out
    } catch (e: Exception) { emptyList() }
}
