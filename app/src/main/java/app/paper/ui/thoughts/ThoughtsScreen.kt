package app.paper.ui.thoughts

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.FileProvider
import app.paper.database.NoteEntity
import app.paper.media.ImageLoader
import app.paper.thoughts.NowPlaying
import app.paper.thoughts.Playing
import app.paper.thoughts.ThoughtOps
import app.paper.thoughts.ThoughtNotes
import app.paper.capture.CaptureActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.paper.PaperApp
import app.paper.database.SourceEntity
import app.paper.database.SourceRow
import app.paper.database.ThoughtEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/** timed: the thought is stamped with a timecode from the stopwatch; otherwise (book) with a page/label. */
private enum class Kind(val key: String, val title: String, val timed: Boolean) {
    SONG("SONG", "Песня", true), MOVIE("MOVIE", "Фильм", true), BOOK("BOOK", "Книга", false), OTHER("OTHER", "Другое", true);
    companion object { fun of(k: String): Kind = values().firstOrNull { it.key == k } ?: OTHER }
}

private fun Kind.icon(): ImageVector = when (this) {
    Kind.SONG -> Icons.Outlined.MusicNote
    Kind.MOVIE -> Icons.Outlined.Movie
    Kind.BOOK -> Icons.Outlined.MenuBook
    Kind.OTHER -> Icons.Outlined.Bookmark
}

internal fun fmtTc(ms: Long): String {
    val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** "75", "1:15", "1:02:03" -> milliseconds; null if it is not a time. */
internal fun parseTc(t: String): Long? {
    if (t.isBlank()) return null
    val p = t.trim().split(":")
    if (p.size > 3) return null
    val n = p.map { it.trim().toLongOrNull() ?: return null }
    val sec = when (n.size) { 1 -> n[0]; 2 -> n[0] * 60 + n[1]; else -> n[0] * 3600 + n[1] * 60 + n[2] }
    return if (sec < 0) null else sec * 1000
}

private val stickerColors = listOf(0xFFFFF1A8, 0xFFFFD9CC, 0xFFD8EBD3, 0xFFD0E4F7, 0xFFE8D9F3)
private val stickerInk = Color(0xFF2B2418)

@Composable
fun ThoughtsScreen(onOpenNote: (String) -> Unit = {}) {
    val app = LocalContext.current.applicationContext as PaperApp
    val dao = remember { app.db.thoughts() }
    val scope = rememberCoroutineScope()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = openId != null) { openId = null }
    val id = openId
    if (id != null) { SourceScreen(id, onOpenNote) { openId = null }; return }

    val sources by remember { dao.observeSources() }.collectAsState(emptyList())
    val all by remember { dao.observeAll() }.collectAsState(emptyList())
    var showAll by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val titles = remember(sources) { sources.associate { it.id to it.title } }
    val noteTitles by remember { app.db.notes().observeCalendar().map { l -> l.associate { n -> n.id to n.title } } }.collectAsState(emptyMap())
    var q by rememberSaveable { mutableStateOf("") }
    var npThought by remember { mutableStateOf<Playing?>(null) }
    val tagRegex = remember { Regex("#[\\p{L}\\p{N}_]+") }
    val tags = remember(all) { all.flatMap { t -> tagRegex.findAll(t.text).map { m -> m.value.lowercase() }.toList() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(14).map { it.key } }
    val shownAll = remember(all, q, titles) { if (q.isBlank()) all else all.filter { it.text.contains(q, true) || (titles[it.sourceId] ?: "").contains(q, true) } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text("Мысли", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 4.dp))
            Text("Записывайте мысли, пока слушаете песню, смотрите фильм или читаете книгу", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
            NowPlayingCard(onThought = { npThought = it })
            Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showAll, onClick = { showAll = false }, label = { Text("Источники") })
                FilterChip(selected = showAll, onClick = { showAll = true }, label = { Text("Все мысли (${all.size})") })
            }
            if (!showAll) {
                if (sources.isEmpty()) EmptyHint("Пока пусто. Нажмите «+», добавьте песню, фильм или книгу и записывайте мысли прямо по ходу.")
                else LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(sources, key = { it.id }) { s -> SourceCard(s) { openId = s.id } }
                }
            } else {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Поиск по мыслям и #тегам") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                if (tags.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tags, key = { it }) { tg -> FilterChip(selected = q.equals(tg, true), onClick = { q = if (q.equals(tg, true)) "" else tg }, label = { Text(tg) }) }
                }
                if (shownAll.isEmpty()) EmptyHint(if (all.isEmpty()) "Мыслей пока нет." else "Ничего не найдено.")
                else LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shownAll, key = { it.id }) { t ->
                        Sticker(t, source = titles[t.sourceId], onOpen = { openId = t.sourceId },
                            noteTitle = t.noteId?.let { noteTitles[it] ?: "Заметка" }, onNote = t.noteId?.let { nid -> { onOpenNote(nid) } },
                            onFull = { scope.launch { onOpenNote(ThoughtNotes.ensure(app, t)) } })
                    }
                }
            }
        }
        FloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Outlined.Add, "Добавить") }
    }
    if (adding) SourceDialog(null, null, null, { adding = false }) { title, kind, url ->
        val nid = UUID.randomUUID().toString(); val now = System.currentTimeMillis()
        scope.launch { dao.upsertSource(SourceEntity(nid, title, kind.key, now, now, url)); openId = nid }
        adding = false
    }
    npThought?.let { p ->
        QuickNpDialog(p, { npThought = null }) { text, open ->
            scope.launch {
                val sid = ThoughtOps.sourceFor(app, p)
                val tid = ThoughtOps.addToSource(app, sid, text, p.positionMs)
                if (open) {
                    val th = dao.thoughtById(tid)
                    if (th != null) onOpenNote(ThoughtNotes.ensure(app, th))
                } else Toast.makeText(app, "Сохранено: ${p.display}", Toast.LENGTH_SHORT).show()
            }
            npThought = null
        }
    }
}

@Composable
private fun NowPlayingCard(onThought: (Playing) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    var enabled by remember { mutableStateOf(NowPlaying.enabled(ctx)) }
    var np by remember { mutableStateOf<Playing?>(null) }
    var hidden by remember { mutableStateOf(app.prefs.getBoolean("np_hint_hidden", false)) }
    val capScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        while (true) {
            enabled = NowPlaying.enabled(ctx)
            np = if (enabled) withContext(Dispatchers.Default) { NowPlaying.current(ctx) } else null
            delay(1500)
        }
    }
    val p = np
    if (p != null) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = .14f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (p.playing) "Сейчас играет" else "На паузе", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(p.display, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(fmtTc(p.positionMs), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = {
                capScope.launch {
                    val sid = ThoughtOps.sourceFor(app, p)
                    ctx.startActivity(CaptureActivity.createIntent(ctx, null, p.display, sid, p.positionMs))
                }
            }) { Icon(Icons.Outlined.ScreenShare, "Записать кусок трека") }
            Button(onClick = { onThought(p) }) { Text("Мысль") }
        }
    } else if (!enabled && !hidden) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp)) {
            Text("Автоопределение песни и времени", fontWeight = FontWeight.SemiBold)
            Text("Разрешите Sofi доступ к уведомлениям: приложение увидит только название трека и секунду, не читая сами уведомления. " +
                "Если пункт серый: Настройки → Приложения → Sofi → ⋮ → «Разрешить ограниченные настройки».",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row {
                TextButton(onClick = { NowPlaying.openSettings(ctx) }) { Text("Включить") }
                TextButton(onClick = { hidden = true; app.prefs.edit().putBoolean("np_hint_hidden", true).apply() }) { Text("Скрыть") }
            }
        }
    }
}

@Composable
private fun QuickNpDialog(p: Playing, onDismiss: () -> Unit, onSave: (String, Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(p.display, maxLines = 2) },
        text = { OutlinedTextField(text, { text = it }, label = { Text("Мысль на ${fmtTc(p.positionMs)}") }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth()) },
        confirmButton = {
            Row {
                TextButton(onClick = { onSave(text.trim(), true) }) { Text("В заметку") }
                TextButton(enabled = text.isNotBlank(), onClick = { onSave(text.trim(), false) }) { Text("Сохранить") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun StickerPhoto(name: String) {
    val ctx = LocalContext.current
    val file = remember(name) { File(ThoughtOps.photosDir(ctx), name) }
    val bmp by produceState<ImageBitmap?>(null, name) { value = ImageLoader.load(file, 900) }
    val b = bmp
    if (b != null) Image(b, null, Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).clickable {
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, "app.paper.files", file)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }, contentScale = ContentScale.FillWidth)
}

@Composable
private fun NotePickerDialog(onDismiss: () -> Unit, onPick: (NoteEntity?) -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val notes by remember { app.db.notes().observeCalendar() }.collectAsState(emptyList())
    var q by remember { mutableStateOf("") }
    val shown = remember(notes, q) { notes.filter { q.isBlank() || it.title.contains(q, true) }.take(40) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Привязать к заметке") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Поиск") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it.id }) { n ->
                        ListItem(headlineContent = { Text(n.title.ifBlank { "Без названия" }, maxLines = 1) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable { onPick(n) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null) }) { Text("Убрать связь") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SourceCard(s: SourceRow, onClick: () -> Unit) {
    val kind = Kind.of(s.kind)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(kind.icon(), null, tint = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
            Text("${kind.title} · ${s.cnt} ${plural(s.cnt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun plural(n: Int): String {
    val m10 = n % 10; val m100 = n % 100
    return if (m100 in 11..14) "мыслей" else when (m10) { 1 -> "мысль"; 2, 3, 4 -> "мысли"; else -> "мыслей" }
}

/** A sticky note. [onTime] makes the timecode chip tappable (jump the stopwatch there). */
@Composable
private fun Sticker(t: ThoughtEntity, source: String? = null, onOpen: (() -> Unit)? = null, onTime: ((Long) -> Unit)? = null,
                    onEdit: (() -> Unit)? = null, onDelete: (() -> Unit)? = null,
                    noteTitle: String? = null, onNote: (() -> Unit)? = null, onLink: (() -> Unit)? = null, onFull: (() -> Unit)? = null) {
    val c = Color(stickerColors[(t.id.hashCode() and Int.MAX_VALUE) % stickerColors.size])
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c).let { if (onOpen != null) it.clickable(onClick = onOpen) else it }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val chip = t.timeMs?.let { fmtTc(it) } ?: t.label.ifBlank { null }
            if (chip != null) {
                Text(chip, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = stickerInk,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0x22000000))
                        .let { m -> if (onTime != null && t.timeMs != null) m.clickable { onTime(t.timeMs) } else m }
                        .padding(horizontal = 8.dp, vertical = 3.dp))
                Spacer(Modifier.width(8.dp))
            }
            if (source != null) Text(source, fontSize = 12.sp, color = stickerInk.copy(.65f), maxLines = 1, modifier = Modifier.weight(1f))
            else Spacer(Modifier.weight(1f))
            if (onLink != null) IconButton(onClick = onLink, Modifier.size(28.dp)) { Icon(Icons.Outlined.OpenInBrowser, "Открыть на этом месте", tint = stickerInk.copy(.6f), modifier = Modifier.size(16.dp)) }
            if (onFull != null) IconButton(onClick = onFull, Modifier.size(28.dp)) { Icon(Icons.Outlined.StickyNote2, "Открыть как заметку", tint = stickerInk.copy(.6f), modifier = Modifier.size(16.dp)) }
            if (onEdit != null) IconButton(onClick = onEdit, Modifier.size(28.dp)) { Icon(Icons.Outlined.Edit, "Изменить", tint = stickerInk.copy(.6f), modifier = Modifier.size(16.dp)) }
            if (onDelete != null) IconButton(onClick = onDelete, Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = stickerInk.copy(.6f), modifier = Modifier.size(16.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        if (t.text.isNotBlank()) Text(t.text, color = stickerInk, fontSize = 15.sp, lineHeight = 21.sp)
        t.photo?.let { StickerPhoto(it) }
        t.noteId?.let { app.paper.media.ThoughtMediaClips(it, stickerInk) }
        if (noteTitle != null) Text("📝 $noteTitle", fontSize = 12.sp, color = stickerInk.copy(.75f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x22000000))
                .let { m -> if (onNote != null) m.clickable(onClick = onNote) else m }.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun SourceScreen(id: String, onOpenNote: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    val dao = remember { app.db.thoughts() }
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    val source by remember(id) { dao.observeSource(id) }.collectAsState(null)
    val thoughts by remember(id) { dao.observeThoughts(id) }.collectAsState(emptyList())
    val kind = Kind.of(source?.kind ?: "OTHER")
    val noteTitles by remember { app.db.notes().observeCalendar().map { l -> l.associate { n -> n.id to n.title } } }.collectAsState(emptyMap())
    var player by remember { mutableStateOf<Playing?>(null) }
    LaunchedEffect(kind) { while (kind.timed) { player = withContext(Dispatchers.Default) { NowPlaying.current(ctx) }; delay(1500) } }
    var photo by remember(id) { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { photo = withContext(Dispatchers.IO) { ThoughtOps.savePhoto(ctx, uri) } }
    }
    fun openLink(ms: Long?) {
        val u = source?.url ?: return
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ThoughtOps.linkAt(u, ms))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // Stopwatch: survives leaving the screen / the app (stored as wall-clock start + offset).
    var off by remember(id) { mutableLongStateOf(prefs.getLong("sw_${id}_off", 0L)) }
    var start by remember(id) { mutableLongStateOf(prefs.getLong("sw_${id}_start", 0L)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(start) { while (start > 0) { now = System.currentTimeMillis(); delay(250) } }
    fun elapsed(): Long = off + if (start > 0) System.currentTimeMillis() - start else 0L
    fun save() { prefs.edit().putLong("sw_${id}_off", off).putLong("sw_${id}_start", start).apply() }
    fun setTime(ms: Long) { off = ms.coerceAtLeast(0); if (start > 0) start = System.currentTimeMillis(); now = System.currentTimeMillis(); save() }
    fun toggle() {
        if (start > 0) { off = elapsed(); start = 0 } else { start = System.currentTimeMillis(); now = start }
        save()
    }
    val shown = off + if (start > 0) (now - start).coerceAtLeast(0) else 0L

    var text by rememberSaveable(id) { mutableStateOf("") }
    var label by rememberSaveable(id) { mutableStateOf("") }
    var editing by remember { mutableStateOf<ThoughtEntity?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var timeDialog by remember { mutableStateOf(false) }

    fun send(open: Boolean = false) {
        val t = text.trim(); if (t.isEmpty() && photo == null && !open) return
        val live = if (kind.timed) NowPlaying.current(ctx)?.takeIf { source?.title?.contains(it.title, true) == true } else null
        val tm = when { !kind.timed -> null; live != null -> live.positionMs; off > 0 || start > 0 -> elapsed(); else -> null }
        val lb = if (kind.timed) "" else label.trim()
        val nowMs = System.currentTimeMillis()
        val ph = photo
        scope.launch {
            val th = ThoughtEntity(UUID.randomUUID().toString(), id, t, tm, lb, nowMs, ph, null)
            dao.upsertThought(th); dao.touchSource(id, nowMs)
            if (open) onOpenNote(ThoughtNotes.ensure(app, th))
        }
        text = ""; photo = null
    }

    var dimOn by remember(id) { mutableStateOf(prefs.getBoolean("dim_$id", false)) }
    Box(Modifier.fillMaxSize()) {
    if (dimOn) Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background.copy(alpha = .8f)))
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад") }
            Column(Modifier.weight(1f)) {
                Text(source?.title ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(kind.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { dimOn = !dimOn; prefs.edit().putBoolean("dim_$id", dimOn).apply() }) {
                Icon(Icons.Outlined.BrightnessMedium, "Затемнить фон", tint = if (dimOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            if (kind.timed) IconButton(onClick = {
                val live = player?.takeIf { source?.title?.contains(it.title, true) == true }
                val pos = live?.positionMs ?: if (off > 0 || start > 0) elapsed() else -1L
                ctx.startActivity(CaptureActivity.createIntent(ctx, null, source?.title, id, pos))
            }) { Icon(Icons.Outlined.ScreenShare, "Записать звук телефона") }
            if (!source?.url.isNullOrBlank()) IconButton(onClick = { openLink(if (kind.timed && (off > 0 || start > 0)) elapsed() else null) }) { Icon(Icons.Outlined.OpenInBrowser, "Открыть ссылку") }
            IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, "Переименовать") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Удалить") }
        }
        if (kind.timed) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fmtTc(shown), fontFamily = FontFamily.Monospace, fontSize = 28.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f).clickable { timeDialog = true }.padding(start = 8.dp))
                IconButton(onClick = { setTime(elapsed() - 10_000) }) { Icon(Icons.Outlined.Replay10, "−10 с") }
                FilledIconButton(onClick = { toggle() }) { Icon(if (start > 0) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (start > 0) "Пауза" else "Старт") }
                IconButton(onClick = { setTime(elapsed() + 10_000) }) { Icon(Icons.Outlined.Forward10, "+10 с") }
            }
            player?.let { p -> TextButton(onClick = { setTime(p.positionMs) }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Взять время из плеера: ${fmtTc(p.positionMs)} · ${p.display}", maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            Text("Нажмите ▶ вместе с началом песни или фильма. Каждая мысль получит таймкод; нажмите на время, чтобы поправить.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
        }
        if (thoughts.isEmpty()) Box(Modifier.weight(1f)) { EmptyHint("Напишите первую мысль ниже.") }
        else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(thoughts, key = { it.id }) { t ->
                Sticker(t, onOpen = { scope.launch { onOpenNote(ThoughtNotes.ensure(app, t)) } }, onTime = { ms -> setTime(ms) }, onEdit = { editing = t },
                    onFull = { scope.launch { onOpenNote(ThoughtNotes.ensure(app, t)) } },
                    onDelete = { scope.launch { val ph = dao.photoOf(t.id); dao.deleteThought(t.id); ThoughtOps.deletePhoto(ctx, ph) } },
                    noteTitle = t.noteId?.let { noteTitles[it] ?: "Заметка" }, onNote = t.noteId?.let { nid -> { onOpenNote(nid) } },
                    onLink = if (!source?.url.isNullOrBlank()) ({ openLink(t.timeMs) }) else null)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!kind.timed) OutlinedTextField(label, { label = it }, label = { Text("Стр.") }, singleLine = true, modifier = Modifier.width(84.dp))
            OutlinedTextField(text, { text = it }, placeholder = { Text("Мысль…") }, maxLines = 4, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp))
            IconButton(onClick = { if (photo != null) { ThoughtOps.deletePhoto(ctx, photo); photo = null } else pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(if (photo != null) Icons.Outlined.Close else Icons.Outlined.AddPhotoAlternate, if (photo != null) "Убрать фото" else "Добавить фото")
            }
            IconButton(onClick = { send(true) }) { Icon(Icons.Outlined.StickyNote2, "Развернуть в заметку") }
            FilledIconButton(onClick = { send() }, enabled = text.isNotBlank() || photo != null) { Icon(Icons.AutoMirrored.Outlined.Send, "Добавить") }
        }
    }
    }

    editing?.let { t ->
        ThoughtDialog(t, kind.timed, { editing = null }) { nt ->
            if (t.photo != null && nt.photo == null) ThoughtOps.deletePhoto(ctx, t.photo)
            scope.launch { dao.upsertThought(nt); dao.touchSource(id, System.currentTimeMillis()) }; editing = null
        }
    }
    if (renaming) source?.let { s ->
        SourceDialog(s.title, Kind.of(s.kind), s.url, { renaming = false }) { title, k, url ->
            scope.launch { dao.upsertSource(s.copy(title = title, kind = k.key, url = url, updatedAt = System.currentTimeMillis())) }; renaming = false
        }
    }
    if (timeDialog) TimeDialog(shown, { timeDialog = false }) { ms -> setTime(ms); timeDialog = false }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Удалить «${source?.title ?: ""}»?") },
        text = { Text("Вместе со всеми мыслями (${thoughts.size}). Это нельзя отменить.") },
        confirmButton = { TextButton(onClick = {
            confirmDelete = false
            prefs.edit().remove("sw_${id}_off").remove("sw_${id}_start").apply()
            scope.launch { dao.photosOf(id).forEach { ThoughtOps.deletePhoto(ctx, it) }; dao.deleteThoughtsOf(id); dao.deleteSource(id) }
            onBack()
        }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } }
    )
}

@Composable
private fun SourceDialog(initialTitle: String?, initialKind: Kind?, initialUrl: String?, onDismiss: () -> Unit, onSave: (String, Kind, String?) -> Unit) {
    var title by remember { mutableStateOf(initialTitle ?: "") }
    var kind by remember { mutableStateOf(initialKind ?: Kind.SONG) }
    var url by remember { mutableStateOf(initialUrl ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialTitle == null) "Новый источник" else "Изменить") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Название (песня, фильм, книга)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { url = it }, label = { Text("Ссылка (YouTube, Spotify…), необязательно") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Kind.values().forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.title) }) }
                }
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = { onSave(title.trim(), kind, url.trim().ifEmpty { null }?.let { u -> if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(u)) u else "https://$u" }) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun ThoughtDialog(t: ThoughtEntity, timed: Boolean, onDismiss: () -> Unit, onSave: (ThoughtEntity) -> Unit) {
    var noteId by remember { mutableStateOf(t.noteId) }
    var noteName by remember { mutableStateOf<String?>(null) }
    var photo by remember { mutableStateOf(t.photo) }
    var picking by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(t.text) }
    var tc by remember { mutableStateOf(t.timeMs?.let { fmtTc(it) } ?: "") }
    var label by remember { mutableStateOf(t.label) }
    val ms = parseTc(tc)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Изменить мысль") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text("Мысль") }, modifier = Modifier.fillMaxWidth())
                if (timed) OutlinedTextField(tc, { tc = it }, label = { Text("Таймкод (мм:сс), можно пусто") }, singleLine = true,
                    isError = tc.isNotBlank() && ms == null, modifier = Modifier.fillMaxWidth())
                else OutlinedTextField(label, { label = it }, label = { Text("Страница / место") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text(if (noteId == null) "Привязать к заметке" else "Заметка: ${noteName ?: "выбрана"}", maxLines = 1) }
                if (photo != null) TextButton(onClick = { photo = null }) { Text("Убрать фото") }
            }
        },
        confirmButton = { TextButton(enabled = (text.isNotBlank() || photo != null) && (tc.isBlank() || ms != null),
            onClick = { onSave(t.copy(text = text.trim(), timeMs = if (timed) ms else t.timeMs, label = if (timed) t.label else label.trim(), photo = photo, noteId = noteId)) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
    if (picking) NotePickerDialog({ picking = false }) { n -> noteId = n?.id; noteName = n?.title?.ifBlank { "Без названия" }; picking = false }
}

@Composable
private fun TimeDialog(current: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var tc by remember { mutableStateOf(fmtTc(current)) }
    val ms = parseTc(tc)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Текущее время") },
        text = { OutlinedTextField(tc, { tc = it }, label = { Text("мм:сс или ч:мм:сс") }, singleLine = true, isError = ms == null, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = ms != null, onClick = { onSave(ms!!) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
