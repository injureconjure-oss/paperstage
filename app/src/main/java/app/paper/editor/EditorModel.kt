package app.paper.editor

import org.json.JSONArray
import kotlin.math.max
import kotlin.math.min

object BT {
    const val PARAGRAPH = "PARAGRAPH"; const val HEADING = "HEADING"; const val BULLET = "BULLET"
    const val NUMBER = "NUMBER"; const val CHECK = "CHECK"; const val QUOTE = "QUOTE"
    const val DIVIDER = "DIVIDER"; const val DRAWING = "DRAWING"; const val LINK = "LINK"
    const val MONEY = "MONEY"; const val TOTAL = "TOTAL"; const val TIMENOTE = "TIMENOTE"
    const val STAFF = "STAFF"
    const val IMAGE = "IMAGE"; const val VIDEO = "VIDEO"; const val AUDIO = "AUDIO"; const val FILE = "FILE"
    val MEDIA = setOf(IMAGE, VIDEO, AUDIO, FILE)
    val TEXT = setOf(PARAGRAPH, HEADING, BULLET, NUMBER, CHECK, QUOTE)
    val LISTS = setOf(BULLET, NUMBER, CHECK)
}

/** Inline style over [s, e). t: B bold, I italic, U underline, S strike. */
data class Span(val s: Int, val e: Int, val t: Char)

data class EBlock(
    val id: String, val type: String = BT.PARAGRAPH, val text: String = "",
    val spans: List<Span> = emptyList(), val checked: Boolean = false, val attachmentId: String? = null
)

data class FocusReq(val id: String, val pos: Int, val tick: Int)

data class EditorState(
    val title: String = "", val blocks: List<EBlock> = emptyList(), val backgroundId: String? = null,
    val loaded: Boolean = false, val saving: Boolean = false,
    val canUndo: Boolean = false, val canRedo: Boolean = false, val focus: FocusReq? = null,
    val style: NoteStyle = NoteStyle()
)

object SpanJson {
    fun encode(l: List<Span>): String {
        val a = JSONArray()
        l.forEach { a.put(JSONArray().put(it.s).put(it.e).put(it.t.toString())) }
        return a.toString()
    }
    fun decode(s: String): List<Span> = try {
        val a = JSONArray(s)
        List(a.length()) { i -> val x = a.getJSONArray(i); Span(x.getInt(0), x.getInt(1), x.getString(2)[0]) }
    } catch (e: Exception) { emptyList() }
}

object SpanOps {
    /** Shifts spans after a text edit (computed from common prefix/suffix). */
    fun adjust(old: String, new: String, spans: List<Span>): List<Span> {
        val m = min(old.length, new.length)
        var p = 0; while (p < m && old[p] == new[p]) p++
        var q = 0; while (q < m - p && old[old.length - 1 - q] == new[new.length - 1 - q]) q++
        val oldEnd = old.length - q; val delta = new.length - old.length
        return spans.mapNotNull { sp ->
            val s = when { sp.s >= oldEnd -> sp.s + delta; sp.s > p -> p; else -> sp.s }
            val e = when { sp.e >= oldEnd -> sp.e + delta; sp.e > p -> p; else -> sp.e }
            val s2 = s.coerceIn(0, new.length); val e2 = e.coerceIn(0, new.length)
            if (e2 > s2) Span(s2, e2, sp.t) else null
        }
    }
    fun covered(spans: List<Span>, t: Char, s: Int, e: Int): Boolean {
        var pos = s
        for (sp in spans.filter { it.t == t }.sortedBy { it.s }) if (sp.s <= pos && sp.e > pos) pos = sp.e
        return pos >= e
    }
    fun subtract(spans: List<Span>, t: Char, s: Int, e: Int): List<Span> = spans.flatMap {
        if (it.t != t || it.e <= s || it.s >= e) listOf(it)
        else listOfNotNull(if (it.s < s) Span(it.s, s, t) else null, if (it.e > e) Span(e, it.e, t) else null)
    }
    fun toggle(spans: List<Span>, t: Char, s: Int, e: Int): List<Span> =
        if (covered(spans, t, s, e)) subtract(spans, t, s, e) else subtract(spans, t, s, e) + Span(s, e, t)
    fun slice(spans: List<Span>, from: Int, to: Int): List<Span> = spans.mapNotNull {
        val s = max(it.s, from); val e = min(it.e, to); if (e > s) Span(s - from, e - from, it.t) else null
    }
    fun shift(spans: List<Span>, by: Int) = spans.map { Span(it.s + by, it.e + by, it.t) }
}
