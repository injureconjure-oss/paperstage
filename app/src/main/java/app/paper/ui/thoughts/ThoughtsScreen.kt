package app.paper.ui.thoughts

import androidx.activity.compose.BackHandler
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
fun ThoughtsScreen() {
    val app = LocalContext.current.applicationContext as PaperApp
    val dao = remember { app.db.thoughts() }
    val scope = rememberCoroutineScope()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = openId != null) { openId = null }
    val id = openId
    if (id != null) { SourceScreen(id) { openId = null }; return }

    val sources by remember { dao.observeSources() }.collectAsState(emptyList())
    val all by remember { dao.observeAll() }.collectAsState(emptyList())
    var showAll by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val titles = remember(sources) { sources.associate { it.id to it.title } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text("Мысли", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 4.dp))
            Text("Записывайте мысли, пока слушаете песню, смотрите фильм или читаете книгу", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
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
                if (all.isEmpty()) EmptyHint("Мыслей пока нет.")
                else LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(all, key = { it.id }) { t ->
                        Sticker(t, source = titles[t.sourceId], onOpen = { openId = t.sourceId })
                    }
                }
            }
        }
        FloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Outlined.Add, "Добавить") }
    }
    if (adding) SourceDialog(null, null, { adding = false }) { title, kind ->
        val nid = UUID.randomUUID().toString(); val now = System.currentTimeMillis()
        scope.launch { dao.upsertSource(SourceEntity(nid, title, kind.key, now, now)); openId = nid }
        adding = false
    }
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
                    onEdit: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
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
            if (onEdit != null) IconButton(onClick = onEdit, Modifier.size(28.dp)) { Icon(Icons.Outlined.Edit, "Изменить", tint = stickerInk.copy(.6f), modifier = Modifier.size(16.dp)) }
            if (onDelete != null) IconButton(onClick = onDelete, Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = stickerInk.copy(.6f), modifier = Modifier.size(16.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(t.text, color = stickerInk, fontSize = 15.sp, lineHeight = 21.sp)
    }
}

@Composable
private fun SourceScreen(id: String, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val dao = remember { app.db.thoughts() }
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    val source by remember(id) { dao.observeSource(id) }.collectAsState(null)
    val thoughts by remember(id) { dao.observeThoughts(id) }.collectAsState(emptyList())
    val kind = Kind.of(source?.kind ?: "OTHER")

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

    fun send() {
        val t = text.trim(); if (t.isEmpty()) return
        val tm = if (kind.timed && (off > 0 || start > 0)) elapsed() else null
        val lb = if (kind.timed) "" else label.trim()
        val nowMs = System.currentTimeMillis()
        scope.launch { dao.upsertThought(ThoughtEntity(UUID.randomUUID().toString(), id, t, tm, lb, nowMs)); dao.touchSource(id, nowMs) }
        text = ""
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад") }
            Column(Modifier.weight(1f)) {
                Text(source?.title ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(kind.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
            Text("Нажмите ▶ вместе с началом песни или фильма. Каждая мысль получит таймкод; нажмите на время, чтобы поправить.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
        }
        if (thoughts.isEmpty()) Box(Modifier.weight(1f)) { EmptyHint("Напишите первую мысль ниже.") }
        else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(thoughts, key = { it.id }) { t ->
                Sticker(t, onTime = { ms -> setTime(ms) }, onEdit = { editing = t }, onDelete = { scope.launch { dao.deleteThought(t.id) } })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!kind.timed) OutlinedTextField(label, { label = it }, label = { Text("Стр.") }, singleLine = true, modifier = Modifier.width(84.dp))
            OutlinedTextField(text, { text = it }, placeholder = { Text("Мысль…") }, maxLines = 4, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp))
            FilledIconButton(onClick = { send() }, enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Outlined.Send, "Добавить") }
        }
    }

    editing?.let { t ->
        ThoughtDialog(t, kind.timed, { editing = null }) { nt ->
            scope.launch { dao.upsertThought(nt); dao.touchSource(id, System.currentTimeMillis()) }; editing = null
        }
    }
    if (renaming) source?.let { s ->
        SourceDialog(s.title, Kind.of(s.kind), { renaming = false }) { title, k ->
            scope.launch { dao.upsertSource(s.copy(title = title, kind = k.key, updatedAt = System.currentTimeMillis())) }; renaming = false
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
            scope.launch { dao.deleteThoughtsOf(id); dao.deleteSource(id) }
            onBack()
        }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } }
    )
}

@Composable
private fun SourceDialog(initialTitle: String?, initialKind: Kind?, onDismiss: () -> Unit, onSave: (String, Kind) -> Unit) {
    var title by remember { mutableStateOf(initialTitle ?: "") }
    var kind by remember { mutableStateOf(initialKind ?: Kind.SONG) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialTitle == null) "Новый источник" else "Изменить") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Название (песня, фильм, книга)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Kind.values().forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.title) }) }
                }
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = { onSave(title.trim(), kind) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun ThoughtDialog(t: ThoughtEntity, timed: Boolean, onDismiss: () -> Unit, onSave: (ThoughtEntity) -> Unit) {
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
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank() && (tc.isBlank() || ms != null),
            onClick = { onSave(t.copy(text = text.trim(), timeMs = if (timed) ms else t.timeMs, label = if (timed) t.label else label.trim())) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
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
