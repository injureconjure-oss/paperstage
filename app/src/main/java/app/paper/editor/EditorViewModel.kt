package app.paper.editor

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.paper.database.*
import app.paper.media.AttachMeta
import app.paper.notes.NoteRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

private data class Snap(val title: String, val blocks: List<EBlock>)

@OptIn(FlowPreview::class)
class EditorViewModel(
    private val repo: NoteRepository, val noteId: String, private val prefs: SharedPreferences
) : ViewModel() {
    private val _s = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _s.asStateFlow()

    private var base: NoteEntity? = null
    private var unsaved = false
    private var tick = 0
    private var lastPush = 0L
    private val undoStack = ArrayDeque<Snap>()
    private val redoStack = ArrayDeque<Snap>()
    private val dirty = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    // cursor info is not UI state (avoids recomposition on every caret move)
    private var activeId: String? = null
    private var selS = 0
    private var selE = 0

    init {
        viewModelScope.launch {
            val (note, rows) = repo.load(noteId)
            base = note
            var blocks = rows.map { EBlock(it.id, it.type, it.text, SpanJson.decode(it.spansJson), it.checked, it.attachmentId) }
            if (blocks.isEmpty()) blocks = listOf(EBlock(newId()))
            var focus: FocusReq? = null
            if (prefs.getString("lastNote", null) == noteId) {
                val bid = prefs.getString("lastBlock", null)
                if (bid != null && blocks.any { it.id == bid }) {
                    activeId = bid
                    focus = FocusReq(bid, prefs.getInt("lastPos", 0), ++tick)
                }
            }
            _s.value = EditorState(note?.title ?: "", blocks, note?.backgroundId, loaded = true, focus = focus, style = NoteStyleJson.decode(note?.styleJson))
        }
        viewModelScope.launch { dirty.debounce(600).collect { persist() } }
    }

    private fun newId() = UUID.randomUUID().toString()

    // ---------- core mutation with undo ----------
    private fun edit(coalesce: Boolean = false, f: (EditorState) -> EditorState) {
        val cur = _s.value
        val now = System.currentTimeMillis()
        if (!(coalesce && now - lastPush < 900 && undoStack.isNotEmpty())) {
            undoStack.addLast(Snap(cur.title, cur.blocks))
            if (undoStack.size > 100) undoStack.removeFirst()
        }
        lastPush = now
        redoStack.clear()
        _s.value = f(cur).copy(canUndo = true, canRedo = false, saving = true)
        unsaved = true
        dirty.tryEmit(Unit)
    }

    fun undo() {
        val snap = undoStack.removeLastOrNull() ?: return
        val cur = _s.value
        redoStack.addLast(Snap(cur.title, cur.blocks)); lastPush = 0
        _s.value = cur.copy(title = snap.title, blocks = snap.blocks, canUndo = undoStack.isNotEmpty(), canRedo = true, saving = true, focus = null)
        unsaved = true; dirty.tryEmit(Unit)
    }

    fun redo() {
        val snap = redoStack.removeLastOrNull() ?: return
        val cur = _s.value
        undoStack.addLast(Snap(cur.title, cur.blocks)); lastPush = 0
        _s.value = cur.copy(title = snap.title, blocks = snap.blocks, canUndo = true, canRedo = redoStack.isNotEmpty(), saving = true, focus = null)
        unsaved = true; dirty.tryEmit(Unit)
    }

    // ---------- text ----------
    fun setTitle(t: String) { if (t != _s.value.title) edit(true) { it.copy(title = t) } }

    fun onText(id: String, text: String, ss: Int, se: Int) {
        val cur = _s.value
        val b = cur.blocks.firstOrNull { it.id == id } ?: return
        activeId = id; selS = ss; selE = se
        if (text == b.text) return
        if ('\n' in text) { split(b, text); return }
        val spans = SpanOps.adjust(b.text, text, b.spans)
        edit(true) { s -> s.copy(blocks = s.blocks.map { if (it.id == id) it.copy(text = text, spans = spans) else it }) }
    }

    fun setActive(id: String, ss: Int, se: Int) { activeId = id; selS = ss; selE = se }

    private fun split(b: EBlock, text: String) {
        val lines = text.split('\n')
        if (b.type in BT.LISTS && b.text.isEmpty() && lines.all { it.isEmpty() }) {
            edit { s -> s.copy(blocks = s.blocks.map { if (it.id == b.id) it.copy(type = BT.PARAGRAPH, checked = false) else it }, focus = FocusReq(b.id, 0, ++tick)) }
            return
        }
        val adjusted = SpanOps.adjust(b.text, text, b.spans)
        var off = 0
        val parts = lines.map { l ->
            val sp = SpanOps.slice(adjusted, off, off + l.length); off += l.length + 1; l to sp
        }
        val nextType = if (b.type == BT.HEADING) BT.PARAGRAPH else b.type
        val first = b.copy(text = parts[0].first, spans = parts[0].second)
        val rest = parts.drop(1).map { EBlock(newId(), nextType, it.first, it.second) }
        val pos = if (rest.size == 1) 0 else rest.last().text.length
        edit { s ->
            val i = s.blocks.indexOfFirst { it.id == b.id }
            val nb = s.blocks.toMutableList(); nb[i] = first; nb.addAll(i + 1, rest)
            activeId = rest.last().id
            s.copy(blocks = nb, focus = FocusReq(rest.last().id, pos, ++tick))
        }
    }

    fun backspaceAtStart(id: String) {
        val s = _s.value
        val i = s.blocks.indexOfFirst { it.id == id }
        if (i < 0) return
        val b = s.blocks[i]
        if (b.type != BT.PARAGRAPH) {
            edit { st -> st.copy(blocks = st.blocks.map { if (it.id == id) it.copy(type = BT.PARAGRAPH, checked = false) else it }, focus = FocusReq(id, 0, ++tick)) }
            return
        }
        if (i == 0) return
        val prev = s.blocks[i - 1]
        if (prev.type == BT.MONEY || prev.type == BT.TOTAL || prev.type == BT.TIMENOTE || prev.type == BT.STAFF) { focusBlock(prev.id, 0); return } // суммы не удаляются случайно
        edit { st ->
            val nb = st.blocks.toMutableList()
            if (prev.type !in BT.TEXT) {
                nb.removeAt(i - 1)
                st.copy(blocks = nb, focus = FocusReq(id, 0, ++tick))
            } else {
                val merged = prev.copy(text = prev.text + b.text, spans = prev.spans + SpanOps.shift(b.spans, prev.text.length))
                nb[i - 1] = merged; nb.removeAt(i)
                activeId = prev.id
                st.copy(blocks = nb, focus = FocusReq(prev.id, prev.text.length, ++tick))
            }
        }
    }

    fun consumeFocus() { _s.update { it.copy(focus = null) } }
    fun focusBlock(id: String, pos: Int) { _s.update { it.copy(focus = FocusReq(id, pos, ++tick)) } }

    // ---------- formatting ----------
    fun toggleStyle(t: Char) {
        val s = _s.value
        val id = activeId ?: s.blocks.lastOrNull { it.type in BT.TEXT }?.id ?: return
        val b = s.blocks.firstOrNull { it.id == id && it.type in BT.TEXT } ?: return
        val (a, e) = if (selS != selE) minOf(selS, selE) to maxOf(selS, selE) else 0 to b.text.length
        if (e <= a) return
        val ns = SpanOps.toggle(b.spans, t, a.coerceAtLeast(0), e.coerceAtMost(b.text.length))
        edit { st -> st.copy(blocks = st.blocks.map { if (it.id == id) it.copy(spans = ns) else it }) }
    }

    fun setType(type: String) {
        val s = _s.value
        val id = activeId ?: s.blocks.lastOrNull { it.type in BT.TEXT }?.id ?: return
        val b = s.blocks.firstOrNull { it.id == id && it.type in BT.TEXT } ?: return
        val nt = if (b.type == type) BT.PARAGRAPH else type
        edit { st -> st.copy(blocks = st.blocks.map { if (it.id == id) it.copy(type = nt, checked = false) else it }) }
    }

    fun toggleCheck(id: String) = edit { s -> s.copy(blocks = s.blocks.map { if (it.id == id) it.copy(checked = !it.checked) else it }) }

    // ---------- structure ----------
    private fun insertAfterActive(s: EditorState, block: EBlock): EditorState {
        val idx = s.blocks.indexOfFirst { it.id == activeId }.let { if (it < 0) s.blocks.lastIndex else it }
        val tail = EBlock(newId())
        val nb = s.blocks.toMutableList(); nb.add(idx + 1, block); nb.add(idx + 2, tail)
        activeId = tail.id
        return s.copy(blocks = nb, focus = FocusReq(tail.id, 0, ++tick))
    }

    fun insertLink(url: String, title: String) = edit { insertAfterActive(it, EBlock(newId(), BT.LINK, LinkData(title, url).encode())) }
    fun insertDivider() = edit { insertAfterActive(it, EBlock(newId(), BT.DIVIDER)) }

    /** Новая строка «название — сумма». Пустой абзац, в котором стоит курсор, заменяется ею. */
    fun insertMoney(afterId: String? = null) = edit { s ->
        val target = afterId ?: activeId
        val idx = s.blocks.indexOfFirst { it.id == target }.let { if (it < 0) s.blocks.lastIndex else it }
        val nb = EBlock(newId(), BT.MONEY, "\n")
        val l = s.blocks.toMutableList()
        val cur = l.getOrNull(idx)
        if (cur != null && afterId == null && cur.type == BT.PARAGRAPH && cur.text.isEmpty()) l[idx] = nb else l.add(idx + 1, nb)
        if (l.last().type != BT.PARAGRAPH) l.add(EBlock(newId()))
        activeId = nb.id
        s.copy(blocks = l, focus = FocusReq(nb.id, 0, ++tick))
    }
    /** Мысль с таймкодом: встаёт под аудиозаписью, мысли внутри записи идут по времени. */
    fun insertTimeNote(afterId: String, ms: Long, text: String) = edit { s ->
        val i = s.blocks.indexOfFirst { it.id == afterId }
        if (i < 0) s else {
            var j = i + 1
            while (j < s.blocks.size && s.blocks[j].type == BT.TIMENOTE && TimeNote.parse(s.blocks[j].text).first <= ms) j++
            val l = s.blocks.toMutableList()
            l.add(j, EBlock(newId(), BT.TIMENOTE, TimeNote.encode(ms, text)))
            if (l.last().type != BT.PARAGRAPH) l.add(EBlock(newId()))
            s.copy(blocks = l)
        }
    }
    /** Расшифровка записи: обычные абзацы под аудио (и под мыслями с таймкодом) — их можно править и находить поиском. */
    fun insertTranscript(attId: String, paragraphs: List<String>) {
        edit { s ->
            val i = s.blocks.indexOfFirst { it.type == BT.AUDIO && it.attachmentId == attId }
            if (i < 0) s else {
                var j = i + 1
                while (j < s.blocks.size && s.blocks[j].type == BT.TIMENOTE) j++
                val l = s.blocks.toMutableList()
                l.addAll(j, paragraphs.map { EBlock(newId(), BT.PARAGRAPH, it) })
                s.copy(blocks = l)
            }
        }
        flush()
    }
    /** Нотный стан для личной партитуры: ноты и рукописные пометки хранятся в тексте блока (JSON). */
    fun insertStaff(clef: String = "G") = edit { insertAfterActive(it, EBlock(newId(), BT.STAFF, StaffJson.encode(Staff(clef = clef)))) }
    fun insertTotal() = edit { insertAfterActive(it, EBlock(newId(), BT.TOTAL)) }
    fun insertDrawing(attId: String) {
        repo.addAttachmentAsync(AttachmentEntity(attId, noteId, "DRAWING", "Рисунок", "image/png",
            "attachments/$noteId/$attId.png", null, 0, null, System.currentTimeMillis()))
        edit { insertAfterActive(it, EBlock(newId(), BT.DRAWING, attachmentId = attId)) }
    }
    fun insertAttachment(m: AttachMeta) {
        repo.addAttachmentAsync(AttachmentEntity(m.id, noteId, m.kind, m.name, m.mime, "attachments/$noteId/${m.file}",
            m.thumb?.let { "attachments/$noteId/$it" }, m.size, m.durationMs, System.currentTimeMillis()))
        val text = if (m.kind == BT.AUDIO || m.kind == BT.FILE) m.name else ""
        edit { insertAfterActive(it, EBlock(newId(), m.kind, text, attachmentId = m.id)) }
    }
    fun setCaption(id: String, text: String) = edit(true) { s -> s.copy(blocks = s.blocks.map { if (it.id == id) it.copy(text = text) else it }) }
    fun touch() { _s.update { it.copy(saving = true) }; unsaved = true; dirty.tryEmit(Unit) }

    fun removeBlock(id: String) = edit { s ->
        val nb = s.blocks.filter { it.id != id }.ifEmpty { listOf(EBlock(newId())) }
        s.copy(blocks = nb)
    }

    fun move(id: String?, dir: Int) {
        val sid = id ?: activeId ?: return
        edit { s ->
            val i = s.blocks.indexOfFirst { it.id == sid }; val j = i + dir
            if (i < 0 || j !in s.blocks.indices) s
            else { val nb = s.blocks.toMutableList(); val t = nb[i]; nb[i] = nb[j]; nb[j] = t; s.copy(blocks = nb) }
        }
    }

    fun setBackground(id: String?) = edit { it.copy(backgroundId = id) }
    fun setCustomBackground(file: String) = edit { it.copy(backgroundId = "custom:$file") }
    /** Restores an older version; the current content is saved as a version first, so nothing is lost. */
    fun restoreVersion(title: String, blocks: List<EBlock>) {
        val cur = _s.value
        repo.addVersionAsync(noteId, cur.title, Snapshot.encode(cur.blocks))
        edit { it.copy(title = title, blocks = blocks.ifEmpty { listOf(EBlock(newId())) }) }
    }
    fun setStyle(f: (NoteStyle) -> NoteStyle) {
        _s.update { it.copy(style = f(it.style), saving = true) }; unsaved = true; dirty.tryEmit(Unit)
    }
    fun resetStyle() {
        // наклейки, оформление карточки и внутренний фон — отдельная настройка, «стандартное оформление» их не трогает
        _s.update { cur ->
            val o = cur.style
            cur.copy(style = NoteStyle(stickers = o.stickers, frame = o.frame, innerBg = o.innerBg, innerFit = o.innerFit, innerAlpha = o.innerAlpha),
                backgroundId = null, saving = true)
        }
        unsaved = true; dirty.tryEmit(Unit)
    }

    // ---------- стикеры ----------
    fun addSticker(stickerId: String, y: Float): String {
        val id = newId()
        setStyle { it.copy(stickers = it.stickers + PlacedSticker(id, stickerId, 0.5f, y, 120f, 0f)) }
        return id
    }
    fun updateSticker(id: String, f: (PlacedSticker) -> PlacedSticker) =
        setStyle { s -> s.copy(stickers = s.stickers.map { if (it.id == id) f(it) else it }) }
    fun removeSticker(id: String) = setStyle { s -> s.copy(stickers = s.stickers.filter { it.id != id }) }
    fun duplicateSticker(id: String): String? {
        val src = _s.value.style.stickers.firstOrNull { it.id == id } ?: return null
        val nid = newId()
        setStyle { it.copy(stickers = it.stickers + src.copy(id = nid, x = (src.x + 0.06f).coerceIn(0f, 1f), y = src.y + 24f)) }
        return nid
    }
    fun clearStickers() = setStyle { it.copy(stickers = emptyList()) }
    fun setFrame(stickerId: String?) = setStyle { it.copy(frame = stickerId) }
    fun setInnerBg(stickerId: String?) = setStyle { it.copy(innerBg = stickerId) }

    // ---------- persistence ----------
    private fun entities(s: EditorState): Pair<NoteEntity, List<BlockEntity>> {
        val now = System.currentTimeMillis()
        val b0 = base ?: NoteEntity(id = noteId, createdAt = now, updatedAt = now)
        val texts = s.blocks.mapNotNull { b ->
            when (b.type) {
                in BT.TEXT -> b.text.takeIf { it.isNotBlank() }
                BT.MONEY -> Money.line(b.text, false).takeIf { it.isNotBlank() }
                else -> null
            }
        }
        val searchable = s.blocks.filter { (it.type in BT.TEXT || it.type in BT.MEDIA || it.type == BT.LINK || it.type == BT.MONEY || it.type == BT.TIMENOTE) && it.text.isNotBlank() }.map { it.text.replace('\n', ' ') }
        val note = b0.copy(
            title = s.title, preview = texts.take(5).joinToString("\n").take(280), searchText = searchable.joinToString("\n"),
            backgroundId = s.backgroundId, styleJson = NoteStyleJson.encode(s.style), hasImages = s.blocks.any { it.type == BT.DRAWING || it.type == BT.IMAGE },
            hasVideo = s.blocks.any { it.type == BT.VIDEO }, hasAudio = s.blocks.any { it.type == BT.AUDIO },
            hasChecklist = s.blocks.any { it.type == BT.CHECK }, updatedAt = now,
            openTasks = s.blocks.count { it.type == BT.CHECK && !it.checked && it.text.isNotBlank() }
        )
        base = note
        val rows = s.blocks.mapIndexed { i, b -> BlockEntity(b.id, noteId, i, b.type, b.text, SpanJson.encode(b.spans), b.attachmentId, b.checked) }
        return note to rows
    }

    private suspend fun persist() {
        val s = _s.value
        if (!s.loaded || !unsaved) { _s.update { it.copy(saving = false) }; return }
        unsaved = false
        val (n, b) = entities(s)
        repo.save(n, b)
        _s.update { it.copy(saving = false) }
    }

    /** Called on pause/close: survives the ViewModel scope via the repository scope. */
    fun flush() {
        val s = _s.value
        if (!s.loaded) return
        activeId?.let { prefs.edit().putString("lastBlock", it).putInt("lastPos", selS).apply() }
        if (unsaved) {
            unsaved = false
            val (n, b) = entities(s)
            repo.saveAsync(n, b)
            _s.update { it.copy(saving = false) }
        }
    }

    /** Current content (including unsaved edits) for export. */
    fun docForExport(): Pair<NoteEntity, List<BlockEntity>> = entities(_s.value)

    fun closeAndCleanup() {
        flush()
        val s = _s.value
        val empty = s.title.isBlank() && s.blocks.all { it.type == BT.PARAGRAPH && it.text.isBlank() }
        if (empty) repo.trashAsync(noteId)
    }

    override fun onCleared() { flush() }
}
