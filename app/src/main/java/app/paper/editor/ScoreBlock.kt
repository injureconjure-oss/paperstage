package app.paper.editor

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.paper.core.theme.LocalCardRadius
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Нота на стане. x – ячейка слева направо (0..COLS-1), p – ступень от нижней линии
 * (0 = нижняя линия, 1 = промежуток над ней, 8 = верхняя линия), d – длительность 1, 2, 4, 8, 16,
 * acc – знак (-1 бемоль, 0 нет, 1 диез), rest – пауза.
 */
data class SNote(val x: Int, val p: Int, val d: Int = 4, val acc: Int = 0, val rest: Boolean = false)

/** strokes: рукописные линии пера, плоский список x,y в долях ширины и высоты стана (0..1). */
/** open = false: блок свёрнут до значка ключа, нажатие на значок разворачивает стан. */
data class Staff(val clef: String = "G", val notes: List<SNote> = emptyList(), val strokes: List<List<Float>> = emptyList(), val open: Boolean = true)

/** Стан хранится в тексте блока (JSON), поэтому схема базы данных не менялась. */
object StaffJson {
    fun encode(s: Staff): String {
        val o = JSONObject().put("clef", s.clef).put("o", s.open)
        val n = JSONArray()
        s.notes.forEach { n.put(JSONArray().put(it.x).put(it.p).put(it.d).put(it.acc).put(if (it.rest) 1 else 0)) }
        o.put("n", n)
        val st = JSONArray()
        s.strokes.forEach { pts ->
            val a = JSONArray()
            pts.forEach { v -> a.put(Math.round(v * 1000f) / 1000.0) }
            st.put(a)
        }
        o.put("s", st)
        return o.toString()
    }

    fun decode(t: String): Staff = try {
        val o = JSONObject(t)
        val n = o.optJSONArray("n") ?: JSONArray()
        val notes = List(n.length()) { i ->
            val a = n.getJSONArray(i)
            SNote(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3), a.getInt(4) == 1)
        }
        val s = o.optJSONArray("s") ?: JSONArray()
        val strokes = List(s.length()) { i ->
            val a = s.getJSONArray(i)
            List(a.length()) { j -> a.getDouble(j).toFloat() }
        }
        Staff(o.optString("clef", "G"), notes, strokes, o.optBoolean("o", true))
    } catch (e: Exception) { Staff() }
}

/** Текстовое описание стана для экспорта (TXT, Markdown, PDF…). */
object StaffText {
    private const val NAMES = "CDEFGAB"

    fun pitch(clef: String, p: Int): String {
        val base = if (clef == "F") 18 else 30 // нижняя линия: G2 в басовом ключе, E4 в скрипичном
        val idx = (base + p).coerceAtLeast(0)
        return NAMES[idx % 7].toString() + (idx / 7)
    }

    fun describe(text: String): String {
        val s = StaffJson.decode(text)
        val head = "Нотный стан (" + (if (s.clef == "F") "басовый" else "скрипичный") + " ключ)"
        val notes = s.notes.sortedWith(compareBy({ it.x }, { it.p })).joinToString(", ") {
            if (it.rest) "пауза 1/${it.d}"
            else pitch(s.clef, it.p) + (if (it.acc > 0) "#" else if (it.acc < 0) "b" else "") + " 1/${it.d}"
        }
        val extra = if (s.strokes.isNotEmpty()) " + рукописные пометки: ${s.strokes.size}" else ""
        return if (notes.isEmpty() && extra.isEmpty()) "$head: пусто" else "$head: $notes$extra".replace(": +", " +")
    }
}

private const val COLS = 12
private const val TREBLE_GLYPH = "\uD834\uDD1E"
private const val BASS_GLYPH = "\uD834\uDD22"

/** Геометрия стана в пикселях: 5 линий, снизу и сверху по 4 интервала для добавочных линий. */
private class Geo(val w: Float, val gap: Float, val left: Float, val right: Float) {
    val bottom = gap * 8f
    val colW get() = (w - left - right) / COLS
    fun x(col: Int) = left + colW * (col + 0.5f)
    fun y(p: Int) = bottom - p * gap / 2f
    fun col(px: Float) = floor((px - left) / colW).toInt().coerceIn(0, COLS - 1)
    fun step(py: Float) = ((bottom - py) / (gap / 2f)).roundToInt().coerceIn(-8, 16)
}

private fun eraseAt(s: Staff, pt: Offset, g: Geo, h: Float): Staff {
    val near = g.gap * 1.1f
    val hit = s.notes.filter { n ->
        val cx = g.x(n.x); val cy = if (n.rest) g.y(4) else g.y(n.p)
        abs(cx - pt.x) < near && abs(cy - pt.y) < near
    }
    val strokes = s.strokes.filter { pts ->
        var close = false
        var i = 0
        while (i + 1 < pts.size && !close) {
            val dx = pts[i] * g.w - pt.x; val dy = pts[i + 1] * h - pt.y
            if (dx * dx + dy * dy < near * near) close = true
            i += 2
        }
        !close
    }
    return if (hit.isEmpty() && strokes.size == s.strokes.size) s else s.copy(notes = s.notes - hit.toSet(), strokes = strokes)
}

private fun DrawScope.drawStrokeLine(pts: List<Float>, w: Float, h: Float, color: Color, sw: Float) {
    if (pts.size < 2) return
    if (pts.size < 4) { drawCircle(color, sw / 2f, Offset(pts[0] * w, pts[1] * h)); return }
    val path = Path()
    path.moveTo(pts[0] * w, pts[1] * h)
    var i = 2
    while (i + 1 < pts.size) { path.lineTo(pts[i] * w, pts[i + 1] * h); i += 2 }
    drawPath(path, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawRest(n: SNote, g: Geo, color: Color) {
    val cx = g.x(n.x); val gap = g.gap
    val sw = 2.dp.toPx()
    when (n.d) {
        1 -> drawRect(color, Offset(cx - gap * 0.7f, g.y(6)), Size(gap * 1.4f, gap * 0.5f))
        2 -> drawRect(color, Offset(cx - gap * 0.7f, g.y(4) - gap * 0.5f), Size(gap * 1.4f, gap * 0.5f))
        4 -> {
            val path = Path()
            path.moveTo(cx - gap * 0.3f, g.y(7)); path.lineTo(cx + gap * 0.3f, g.y(6))
            path.lineTo(cx - gap * 0.3f, g.y(5)); path.lineTo(cx + gap * 0.3f, g.y(4)); path.lineTo(cx - gap * 0.1f, g.y(3))
            drawPath(path, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        else -> {
            drawLine(color, Offset(cx + gap * 0.35f, g.y(6)), Offset(cx - gap * 0.35f, g.y(2)), sw, StrokeCap.Round)
            drawCircle(color, gap * 0.22f, Offset(cx - gap * 0.2f, g.y(6)))
            if (n.d >= 16) drawCircle(color, gap * 0.22f, Offset(cx - gap * 0.45f, g.y(4)))
        }
    }
}

private fun DrawScope.drawNoteHead(n: SNote, g: Geo, color: Color, paint: Paint) {
    val cx = g.x(n.x); val cy = g.y(n.p); val gap = g.gap
    val rx = gap * 0.62f; val ry = gap * 0.45f
    val lw = 1.4.dp.toPx()
    // добавочные линии
    var q = -2
    while (q >= n.p) { drawLine(color, Offset(cx - rx * 1.7f, g.y(q)), Offset(cx + rx * 1.7f, g.y(q)), lw); q -= 2 }
    q = 10
    while (q <= n.p) { drawLine(color, Offset(cx - rx * 1.7f, g.y(q)), Offset(cx + rx * 1.7f, g.y(q)), lw); q += 2 }
    // головка
    val filled = n.d >= 4
    rotate(-20f, Offset(cx, cy)) {
        drawOval(color, Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f), style = if (filled) Fill else Stroke(width = if (n.d == 1) 2.2.dp.toPx() else 1.7.dp.toPx()))
    }
    // штиль и хвостики
    if (n.d >= 2) {
        val up = n.p < 8
        val sx = if (up) cx + rx * 0.92f else cx - rx * 0.92f
        val y2 = if (up) cy - gap * 3.5f else cy + gap * 3.5f
        drawLine(color, Offset(sx, cy), Offset(sx, y2), lw)
        if (n.d >= 8) {
            val flags = if (n.d >= 16) 2 else 1
            for (f in 0 until flags) {
                val off = f * gap * 0.9f * (if (up) 1f else -1f)
                val path = Path()
                path.moveTo(sx, y2 + off)
                if (up) path.quadraticBezierTo(sx + gap * 1.2f, y2 + off + gap * 1.0f, sx + gap * 0.8f, y2 + off + gap * 2.2f)
                else path.quadraticBezierTo(sx + gap * 1.2f, y2 + off - gap * 1.0f, sx + gap * 0.8f, y2 + off - gap * 2.2f)
                drawPath(path, color, style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
    // знак альтерации
    if (n.acc != 0) {
        paint.color = color.toArgb(); paint.textSize = gap * 2.3f
        drawContext.canvas.nativeCanvas.drawText(if (n.acc > 0) "\u266F" else "\u266D", cx - rx - gap * 1.1f, cy + gap * 0.55f, paint)
    }
}

/**
 * Блок «нотный стан» личной партитуры. Тап ставит ноту (по ступеням линейки), перо рисует от руки,
 * ластик стирает. Внутри обычной заметки: между станами можно писать текст, добавлять ссылки, фото и звук.
 */
@Composable
fun StaffBlock(b: EBlock, color: Color, vm: EditorViewModel) {
    val staff = remember(b.text) { StaffJson.decode(b.text) }
    val cur by rememberUpdatedState(staff)
    val saveStaff: (Staff) -> Unit = { s -> vm.setCaption(b.id, StaffJson.encode(s)) }
    val upd: (Staff) -> Unit by rememberUpdatedState(saveStaff)
    var editing by remember(b.id) { mutableStateOf(staff.notes.isEmpty() && staff.strokes.isEmpty()) }
    var mode by remember(b.id) { mutableStateOf("note") }
    var dur by remember(b.id) { mutableIntStateOf(4) }
    var acc by remember(b.id) { mutableIntStateOf(0) }
    var rest by remember(b.id) { mutableStateOf(false) }
    val live = remember(b.id) { mutableStateListOf<Offset>() }

    val density = LocalDensity.current
    val gap = with(density) { 15.dp.toPx() }
    val leftPad = with(density) { 48.dp.toPx() }
    val rightPad = with(density) { 12.dp.toPx() }
    val paint = remember { Paint().apply { isAntiAlias = true } }
    val clefOk = remember { paint.hasGlyph(TREBLE_GLYPH) && paint.hasGlyph(BASS_GLYPH) }
    val shape = RoundedCornerShape(LocalCardRadius.current.dp)

    // свёрнутый стан: только значок ключа слева, нажатие разворачивает
    if (!staff.open) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(shape)
                .background(color.copy(alpha = .05f)).border(0.5.dp, color.copy(.28f), shape)
                .clickable { upd(cur.copy(open = true)) }.padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (clefOk) Text(if (staff.clef == "F") BASS_GLYPH else TREBLE_GLYPH, color = color, fontSize = 30.sp, modifier = Modifier.padding(horizontal = 6.dp))
            else Icon(Icons.Outlined.MusicNote, "Развернуть стан", tint = color, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp).size(24.dp))
            Text(
                if (staff.notes.isEmpty() && staff.strokes.isEmpty()) "Нотный стан · нажмите на ключ" else "Нотный стан · нот: ${staff.notes.size}",
                color = color.copy(.6f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { vm.removeBlock(b.id) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = color.copy(.55f), modifier = Modifier.size(17.dp)) }
        }
        return
    }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(shape)
            .background(color.copy(alpha = .05f)).border(0.5.dp, color.copy(.28f), shape)
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (staff.clef == "F") "Стан · басовый ключ" else "Стан · скрипичный ключ", color = color.copy(.6f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.move(b.id, -1) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.ArrowUpward, "Вверх", tint = color.copy(.55f), modifier = Modifier.size(17.dp)) }
            IconButton(onClick = { vm.move(b.id, 1) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.ArrowDownward, "Вниз", tint = color.copy(.55f), modifier = Modifier.size(17.dp)) }
            IconButton(onClick = { upd(cur.copy(open = false)) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.ExpandLess, "Свернуть", tint = color.copy(.55f), modifier = Modifier.size(19.dp)) }
            IconButton(onClick = { editing = !editing }, Modifier.size(34.dp)) { Icon(if (editing) Icons.Outlined.Check else Icons.Outlined.Edit, if (editing) "Готово" else "Править", tint = color, modifier = Modifier.size(19.dp)) }
            IconButton(onClick = { vm.removeBlock(b.id) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = color.copy(.55f), modifier = Modifier.size(17.dp)) }
        }
        Canvas(
            Modifier.fillMaxWidth().height(180.dp)
                .pointerInput(editing, mode) {
                    if (editing && mode != "pen") detectTapGestures(onTap = { off ->
                        val g = Geo(size.width.toFloat(), gap, leftPad, rightPad)
                        val s = cur
                        if (mode == "erase") upd(eraseAt(s, off, g, size.height.toFloat()))
                        else {
                            val col = g.col(off.x)
                            val note = if (rest) SNote(col, 4, dur, 0, true) else SNote(col, g.step(off.y), dur, acc, false)
                            val same = s.notes.firstOrNull { it.x == col && it.rest == note.rest && (note.rest || it.p == note.p) }
                            upd(s.copy(notes = if (same != null) s.notes - same else s.notes + note))
                        }
                    })
                }
                .pointerInput(editing, mode) {
                    if (editing && mode != "note") {
                        var work = cur
                        detectDragGestures(
                            onDragStart = { off ->
                                work = cur
                                if (mode == "pen") { live.clear(); live.add(off) }
                                else { val g = Geo(size.width.toFloat(), gap, leftPad, rightPad); work = eraseAt(work, off, g, size.height.toFloat()); upd(work) }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                if (mode == "pen") { if (live.isEmpty() || (change.position - live.last()).getDistance() > 3f) live.add(change.position) }
                                else { val g = Geo(size.width.toFloat(), gap, leftPad, rightPad); val n = eraseAt(work, change.position, g, size.height.toFloat()); if (n !== work) { work = n; upd(work) } }
                            },
                            onDragEnd = {
                                if (mode == "pen" && live.size > 1) {
                                    val w = size.width.toFloat(); val h = size.height.toFloat()
                                    val pts = ArrayList<Float>(live.size * 2)
                                    live.forEach { pts.add(it.x / w); pts.add(it.y / h) }
                                    upd(cur.copy(strokes = cur.strokes + listOf(pts)))
                                }
                                live.clear()
                            },
                            onDragCancel = { live.clear() }
                        )
                    }
                }
        ) {
            val g = Geo(size.width, gap, leftPad, rightPad)
            val lw = 1.3.dp.toPx()
            val line = color.copy(alpha = .8f)
            for (i in 0..4) { val y = g.bottom - i * gap; drawLine(line, Offset(0f, y), Offset(size.width, y), lw) }
            val topY = g.bottom - 4 * gap
            drawLine(line, Offset(2.dp.toPx(), topY), Offset(2.dp.toPx(), g.bottom), lw * 1.6f)
            for (k in 1..2) { val x = g.left + g.colW * 4 * k; drawLine(line, Offset(x, topY), Offset(x, g.bottom), lw) }
            drawLine(line, Offset(size.width - 3.dp.toPx(), topY), Offset(size.width - 3.dp.toPx(), g.bottom), lw * 2.4f)
            // ключ
            val nc = drawContext.canvas.nativeCanvas
            paint.color = color.toArgb()
            if (staff.clef == "F") {
                if (clefOk) { paint.textSize = gap * 4f; nc.drawText(BASS_GLYPH, 6.dp.toPx(), g.bottom - gap * 3f, paint) }
                else { paint.textSize = gap * 3.2f; nc.drawText("F", 12.dp.toPx(), g.bottom - gap * 1.2f, paint) }
            } else {
                if (clefOk) { paint.textSize = gap * 4f; nc.drawText(TREBLE_GLYPH, 6.dp.toPx(), g.bottom - gap, paint) }
                else { paint.textSize = gap * 3.2f; nc.drawText("G", 12.dp.toPx(), g.bottom - gap * 1.2f, paint) }
            }
            // рукописные линии под нотами
            val sw = 1.8.dp.toPx()
            staff.strokes.forEach { drawStrokeLine(it, size.width, size.height, color, sw) }
            if (live.size > 1) {
                val path = Path()
                path.moveTo(live[0].x, live[0].y)
                for (i in 1 until live.size) path.lineTo(live[i].x, live[i].y)
                drawPath(path, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            staff.notes.forEach { if (it.rest) drawRest(it, g, color) else drawNoteHead(it, g, color, paint) }
        }
        if (editing) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = mode == "note", onClick = { mode = "note" }, label = { Text("Ноты") })
                    FilterChip(selected = mode == "pen", onClick = { mode = "pen" }, label = { Text("Перо") })
                    FilterChip(selected = mode == "erase", onClick = { mode = "erase" }, label = { Text("Ластик") })
                    listOf(1 to "1", 2 to "1/2", 4 to "1/4", 8 to "1/8", 16 to "1/16").forEach { (d, t) ->
                        FilterChip(selected = dur == d, onClick = { dur = d }, label = { Text(t) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = acc == 0, onClick = { acc = 0 }, label = { Text("\u266E") })
                    FilterChip(selected = acc == 1, onClick = { acc = 1 }, label = { Text("\u266F") })
                    FilterChip(selected = acc == -1, onClick = { acc = -1 }, label = { Text("\u266D") })
                    FilterChip(selected = rest, onClick = { rest = !rest }, label = { Text("Пауза") })
                    FilterChip(selected = staff.clef == "F", onClick = { upd(cur.copy(clef = if (cur.clef == "F") "G" else "F")) }, label = { Text("Басовый ключ") })
                    TextButton(onClick = { upd(Staff(clef = cur.clef)) }) { Text("Очистить") }
                }
            }
        }
    }
}
