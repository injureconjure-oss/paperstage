@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.paper.draw

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.paper.ui.common.BgImage
import app.paper.ui.common.BgInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.random.Random

class DrawState(val w: Int, val h: Int) {
    val base: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val live: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private val bc = Canvas(base)
    private val lc = Canvas(live)
    val strokes = mutableListOf<Stroke>()
    private val redone = mutableListOf<Stroke>()
    var version by mutableIntStateOf(0)
    var canUndo by mutableStateOf(false)
    var canRedo by mutableStateOf(false)
    var changed = false
    var liveHighlight = false

    private var cur: MutableList<Pt>? = null
    private var tool = Tool.PENCIL; private var color = 0; private var size = 6f; private var seed = 0L

    fun addLoaded(list: List<Stroke>, sx: Float, sy: Float) {
        strokes.addAll(list.map { s -> s.copy(size = s.size * sx, pts = s.pts.map { it.copy(x = it.x * sx, y = it.y * sy) }) })
        rerender()
    }

    private fun refresh() { canUndo = strokes.isNotEmpty(); canRedo = redone.isNotEmpty(); version++ }

    fun rerender() {
        base.eraseColor(0); live.eraseColor(0)
        strokes.forEach { BrushRenderer.draw(bc, it) }
        refresh()
    }

    fun begin(t: Tool, col: Int, sz: Float, p: Pt) {
        tool = t; color = col; size = sz; seed = Random.nextLong()
        cur = mutableListOf(p)
        liveHighlight = t == Tool.HIGHLIGHTER
        if (t == Tool.ERASER) BrushRenderer.erase(bc, listOf(p), sz)
        else { live.eraseColor(0); BrushRenderer.draw(lc, Stroke(t, col, sz, seed, cur!!)) }
        version++
    }

    fun move(p: Pt) {
        val c = cur ?: return
        c.add(p)
        if (tool == Tool.ERASER) BrushRenderer.erase(bc, c.takeLast(3), size)
        else { live.eraseColor(0); BrushRenderer.draw(lc, Stroke(tool, color, size, seed, c)) }
        version++
    }

    fun end() {
        val c = cur ?: return
        val s = Stroke(tool, color, size, seed, c.toList())
        if (tool != Tool.ERASER) { BrushRenderer.draw(bc, s); live.eraseColor(0) }
        strokes.add(s); redone.clear(); cur = null; liveHighlight = false; changed = true
        refresh()
    }

    fun undo() { if (strokes.isEmpty()) return; redone.add(strokes.removeAt(strokes.lastIndex)); changed = true; rerender() }
    fun redo() { if (redone.isEmpty()) return; strokes.add(redone.removeAt(redone.lastIndex)); changed = true; rerender() }
}

private val palette = listOf(0xFF1A1A1A, 0xFF4A4A4A, 0xFF7A1F2B, 0xFFC0392B, 0xFFD9822B, 0xFFE8C547, 0xFF3E7C59,
    0xFF2A7F8E, 0xFF2F5C8F, 0xFF1B2A49, 0xFF6B4C9A, 0xFF6B4A2F, 0xFFF5F1E8).map { Color(it) }

private fun normP(p: Float) = if (p <= 0.01f || p >= 0.99f) -1f else p

@Composable
fun DrawingScreen(
    noteId: String, attachmentId: String?, background: BgInfo?,
    onClose: () -> Unit, onSaved: (attId: String, isNew: Boolean) -> Unit
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    var ds by remember { mutableStateOf<DrawState?>(null) }
    var tool by remember { mutableStateOf(Tool.PENCIL) }
    var color by remember { mutableStateOf(palette[0]) }
    var sizeDp by remember { mutableFloatStateOf(3f) }
    var saving by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val toolNow by rememberUpdatedState(tool)
    val colorNow by rememberUpdatedState(color)
    val sizeNow by rememberUpdatedState(sizeDp)
    val multiply = remember { Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) } }

    fun requestClose() { if (ds?.changed == true) confirm = true else onClose() }
    BackHandler { requestClose() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { requestClose() }) { Icon(Icons.Outlined.Close, "Закрыть") }
            IconButton(onClick = { ds?.undo() }, enabled = ds?.canUndo == true) { Icon(Icons.Outlined.Undo, "Отменить") }
            IconButton(onClick = { ds?.redo() }, enabled = ds?.canRedo == true) { Icon(Icons.Outlined.Redo, "Повторить") }
            Spacer(Modifier.weight(1f))
            Button(enabled = !saving && ds != null, onClick = {
                val s = ds ?: return@Button
                if (s.strokes.isEmpty() && attachmentId == null) { onClose(); return@Button }
                saving = true
                scope.launch {
                    val id = attachmentId ?: UUID.randomUUID().toString()
                    withContext(Dispatchers.IO) { DrawingStore.save(ctx, noteId, id, s.w, s.h, s.strokes.toList(), s.base) }
                    onSaved(id, attachmentId == null)
                }
            }) { Text(if (saving) "Сохранение…" else "Готово") }
            Spacer(Modifier.width(8.dp))
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp).clip(MaterialTheme.shapes.medium)
                .border(0.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                .onSizeChanged { sz ->
                    if (ds == null && sz.width > 0 && sz.height > 0) {
                        val st = DrawState(sz.width, sz.height)
                        if (attachmentId != null) DrawingStore.load(ctx, noteId, attachmentId)?.let {
                            st.addLoaded(it.strokes, sz.width / it.w.toFloat(), sz.height / it.h.toFloat())
                        }
                        ds = st
                    }
                }
        ) {
            if (background != null) BgImage(background, Modifier.matchParentSize())
            else Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant))
            val s = ds
            if (s != null) {
                androidx.compose.foundation.Canvas(
                    Modifier.matchParentSize().pointerInput(s, saving) {
                        if (saving) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val px = sizeNow * density
                            s.begin(toolNow, colorNow.toArgb(), px, Pt(down.position.x, down.position.y, normP(down.pressure), down.uptimeMillis))
                            do {
                                val ev = awaitPointerEvent()
                                for (ch in ev.changes) if (ch.id == down.id) {
                                    ch.historical.forEach { h -> s.move(Pt(h.position.x, h.position.y, normP(ch.pressure), h.uptimeMillis)) }
                                    s.move(Pt(ch.position.x, ch.position.y, normP(ch.pressure), ch.uptimeMillis))
                                    ch.consume()
                                }
                            } while (ev.changes.any { it.pressed })
                            s.end()
                        }
                    }
                ) {
                    s.version // subscribe to redraws
                    drawIntoCanvas { c ->
                        c.nativeCanvas.drawBitmap(s.base, 0f, 0f, null)
                        c.nativeCanvas.drawBitmap(s.live, 0f, 0f, if (s.liveHighlight) multiply else null)
                    }
                }
            }
        }
        Column(Modifier.padding(vertical = 8.dp)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Tool.values().toList()) { t -> FilterChip(selected = tool == t, onClick = { tool = t }, label = { Text(t.title) }) }
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(palette) { c ->
                    Box(Modifier.size(32.dp).clip(CircleShape).background(c)
                        .border(if (color == c) 3.dp else 0.5.dp, if (color == c) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { color = c })
                }
            }
            Slider(value = sizeDp, onValueChange = { sizeDp = it }, valueRange = 1f..16f, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Выйти без сохранения?") }, text = { Text("Несохранённые штрихи будут потеряны.") },
        confirmButton = { TextButton(onClick = { confirm = false; onClose() }) { Text("Выйти") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Остаться") } }
    )
}
