package app.paper.stickers

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.paper.editor.EditorState
import app.paper.editor.EditorViewModel
import app.paper.editor.PlacedSticker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ---------------------------------------------------------------- картинки

/** Загруженная картинка стикера по id (null, пока грузится или если стикера нет в библиотеке). */
@Composable
fun rememberStickerImg(id: String?, maxPx: Int = 800): StickerImg? {
    val ctx = LocalContext.current
    val list by StickerStore.stickers.collectAsState()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { StickerStore.init(ctx) } }
    val s = remember(list, id) { if (id == null) null else list.firstOrNull { it.id == id } }
    val img by produceState<StickerImg?>(null, s?.id, s?.file, maxPx) {
        value = if (s == null) null else StickerImages.load(ctx, s, maxPx)
    }
    return if (s == null) null else img
}

@Composable
fun StickerThumb(s: Sticker, modifier: Modifier, px: Int = 300) {
    val ctx = LocalContext.current
    val img by produceState<StickerImg?>(null, s.id, s.file, px) { value = StickerImages.load(ctx, s, px) }
    img?.let { Image(it.bmp, s.name, modifier, contentScale = ContentScale.Fit) }
}

// ---------------------------------------------------------------- библиотека

/** Отдельная страница библиотеки (раздел «Ещё → Стикеры»). */
@Composable
fun StickerLibraryPage() {
    Column(Modifier.fillMaxSize()) { StickerLibraryContent(onPick = null, modifier = Modifier.weight(1f)) }
}

/** Шторка с библиотекой для выбора стикера. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerPickerSheet(onPick: (Sticker) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val h = LocalConfiguration.current.screenHeightDp.dp * 0.85f
        StickerLibraryContent(onPick = onPick, modifier = Modifier.height(h))
    }
}

private const val CAT_ALL = "\u0000all"
private const val CAT_FAV = "\u0000fav"
private const val CAT_RECENT = "\u0000recent"

/** Библиотека: поиск по названию и тегам, категории, избранное, недавние, добавление картинок и ZIP. onPick == null — режим управления. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickerLibraryContent(onPick: ((Sticker) -> Unit)?, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { StickerStore.init(ctx) } }
    val all by StickerStore.stickers.collectAsState()
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(CAT_ALL) }
    var editing by remember { mutableStateOf<Sticker?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun doImport(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        busy = true
        scope.launch {
            val r = StickerStore.importUris(ctx, uris)
            busy = false
            Toast.makeText(ctx, "Добавлено: ${r.added}" + if (r.skipped > 0) ", пропущено: ${r.skipped} (дубли или не картинки)" else "", Toast.LENGTH_LONG).show()
        }
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { doImport(it) }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { doImport(it) }

    val cats = remember(all) { StickerCats.all.filter { c -> all.any { it.category == c } } + all.map { it.category }.distinct().filter { it !in StickerCats.all } }
    val index = remember(all) { all.associate { it.id to StickerSearch.doc(it.name, it.category, it.tags) } }
    val shown = remember(all, cat, query) {
        val inCat = all.filter { s ->
            when (cat) { CAT_ALL -> true; CAT_FAV -> s.fav; CAT_RECENT -> s.usedAt > 0; else -> s.category == cat }
        }
        val ordered = if (cat == CAT_RECENT) inCat.sortedByDescending { it.usedAt } else inCat.sortedBy { it.addedAt }
        val found = StickerSearch.filter(ordered, query) { index.getValue(it.id) }
        if (cat == CAT_RECENT) found.take(40) else found
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (onPick == null) "Библиотека стикеров" else "Выберите стикер", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickImages.launch(arrayOf("image/*")) }, enabled = !busy) {
                Icon(Icons.Outlined.AddPhotoAlternate, null); Spacer(Modifier.width(6.dp)); Text("Картинки")
            }
            OutlinedButton(onClick = { pickZip.launch(arrayOf("*/*")) }, enabled = !busy) {
                Icon(Icons.Outlined.Archive, null); Spacer(Modifier.width(6.dp)); Text("ZIP")
            }
        }
        OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Поиск по названию и тегам") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Очистить") } },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(selected = cat == CAT_ALL, onClick = { cat = CAT_ALL }, label = { Text("Все (${all.size})") }) }
            item { FilterChip(selected = cat == CAT_FAV, onClick = { cat = CAT_FAV }, label = { Text("Избранное") }, leadingIcon = { Icon(Icons.Outlined.Star, null, Modifier.size(16.dp)) }) }
            item { FilterChip(selected = cat == CAT_RECENT, onClick = { cat = CAT_RECENT }, label = { Text("Недавние") }, leadingIcon = { Icon(Icons.Outlined.History, null, Modifier.size(16.dp)) }) }
            items(cats) { c -> FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) }) }
        }
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) {
            Text(if (all.isEmpty()) "Библиотека пуста. Добавьте картинки или ZIP-архив." else "Ничего не найдено.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
            if (cat != CAT_ALL && query.isNotBlank()) TextButton(onClick = { cat = CAT_ALL }) { Text("Искать во всех категориях") }
        }
        LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.weight(1f, fill = true).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.id }) { s ->
                Column(Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f))
                    .combinedClickable(onClick = { if (onPick != null) onPick(s) else editing = s }, onLongClick = { editing = s }).padding(6.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                        StickerThumb(s, Modifier.fillMaxSize())
                        Icon(if (s.fav) Icons.Outlined.Star else Icons.Outlined.StarBorder, "Избранное",
                            tint = if (s.fav) Color(0xFFE8A317) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.TopEnd).size(26.dp).clip(RoundedCornerShape(13.dp)).clickable { StickerStore.toggleFav(s.id) }.padding(3.dp))
                    }
                    Text(s.name, style = MaterialTheme.typography.labelSmall, minLines = 2, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
    editing?.let { s -> StickerEditDialog(s) { editing = null } }
}

@Composable
private fun StickerEditDialog(s: Sticker, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember(s.id) { mutableStateOf(s.name) }
    var cat by remember(s.id) { mutableStateOf(s.category) }
    var tags by remember(s.id) { mutableStateOf(s.tags) }
    var newTag by remember { mutableStateOf("") }
    var confirmDel by remember { mutableStateOf(false) }
    fun addTags() {
        val parts = newTag.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isNotEmpty()) tags = StickerStore.normTags(tags + parts)
        newTag = ""
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Стикер") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StickerThumb(s, Modifier.align(Alignment.CenterHorizontally).size(110.dp), 400)
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Название") }, modifier = Modifier.fillMaxWidth())
                Text("Категория", style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(StickerCats.all + (if (cat !in StickerCats.all) listOf(cat) else emptyList())) { c ->
                        FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) })
                    }
                }
                Text("Теги", style = MaterialTheme.typography.labelSmall)
                if (tags.isEmpty()) Text("Тегов нет", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tags) { t ->
                        InputChip(selected = false, onClick = { tags = tags - t }, label = { Text("#$t") },
                            trailingIcon = { Icon(Icons.Outlined.Close, "Убрать тег", Modifier.size(16.dp)) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newTag, { newTag = it }, singleLine = true, placeholder = { Text("Новый тег (через запятую)") }, modifier = Modifier.weight(1f))
                    TextButton(enabled = newTag.isNotBlank(), onClick = { addTags() }) { Text("Добавить") }
                }
                TextButton(onClick = {
                    val (c, t) = StickerCats.classify(name)
                    cat = c; tags = StickerStore.normTags(tags + t)
                }) { Text("Определить категорию и теги автоматически") }
                if (!confirmDel) TextButton(onClick = { confirmDel = true }) { Text("Удалить из библиотеки", color = MaterialTheme.colorScheme.error) }
                else Column {
                    Text("Стикер пропадёт и из заметок, где он использован.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { StickerStore.delete(ctx, s.id); onDismiss() }) { Text("Да, удалить", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parts = newTag.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
                StickerStore.update(s.id, name, cat, tags + parts); onDismiss()
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

// ---------------------------------------------------------------- стикеры в заметке

/** Слой наклеек поверх текста. y наклейки — в dp от начала заметки, scrollPx — текущая прокрутка. */
@Composable
fun StickerLayer(
    stickers: List<PlacedSticker>, scrollPx: () -> Float, selectedId: String?, onSelect: (String?) -> Unit,
    onChange: (String, (PlacedSticker) -> PlacedSticker) -> Unit, onDelete: (String) -> Unit, modifier: Modifier = Modifier,
    interactive: Boolean = true, onDuplicate: ((String) -> Unit)? = null
) {
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current.density
        val wPx = constraints.maxWidth.toFloat()
        // пока стикер отлеплен: двумя пальцами в любом месте можно менять размер и угол, тап мимо — закрепить
        val active = if (interactive) selectedId else null
        if (active != null) Box(Modifier.fillMaxSize()
            .pointerInput(active) { detectTapGestures(onTap = { onSelect(null) }) }
            .pointerInput(active) {
                detectTransformGestures { _, _, zoom, rot ->
                    onChange(active) { q -> q.copy(size = (q.size * zoom).coerceIn(30f, 900f), rot = q.rot + rot) }
                }
            })
        stickers.forEach { p ->
            key(p.id) { PlacedStickerView(p, wPx, density, scrollPx, interactive && p.id == selectedId, interactive, onSelect, onChange) }
        }
        val sel = if (interactive) stickers.firstOrNull { it.id == selectedId } else null
        if (sel != null) {
            Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = .96f), shadowElevation = 6.dp) {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onChange(sel.id) { it.copy(size = (it.size / 1.15f).coerceIn(30f, 900f)) } }) { Icon(Icons.Outlined.ZoomOut, "Меньше") }
                    IconButton(onClick = { onChange(sel.id) { it.copy(size = (it.size * 1.15f).coerceIn(30f, 900f)) } }) { Icon(Icons.Outlined.ZoomIn, "Больше") }
                    IconButton(onClick = { onChange(sel.id) { it.copy(rot = it.rot - 15f) } }) { Icon(Icons.Outlined.RotateLeft, "Повернуть влево") }
                    IconButton(onClick = { onChange(sel.id) { it.copy(rot = it.rot + 15f) } }) { Icon(Icons.Outlined.RotateRight, "Повернуть вправо") }
                    if (onDuplicate != null) IconButton(onClick = { onDuplicate(sel.id) }) { Icon(Icons.Outlined.ContentCopy, "Копия") }
                    IconButton(onClick = { onDelete(sel.id) }) { Icon(Icons.Outlined.Delete, "Убрать наклейку", tint = MaterialTheme.colorScheme.error) }
                    IconButton(onClick = { onSelect(null) }) { Icon(Icons.Outlined.PushPin, "Закрепить") }
                }
            }
        }
    }
}

@Composable
private fun PlacedStickerView(
    p: PlacedSticker, wPx: Float, density: Float, scrollPx: () -> Float, selected: Boolean, interactive: Boolean,
    onSelect: (String?) -> Unit, onChange: (String, (PlacedSticker) -> PlacedSticker) -> Unit
) {
    val img = rememberStickerImg(p.stickerId, 600) ?: return
    val cur by rememberUpdatedState(p)
    val wDp = p.size.dp
    val hDp = (p.size / img.aspect).dp
    val wPxS = p.size * density
    val hPxS = p.size / img.aspect * density
    Box(
        Modifier
            .offset { IntOffset((p.x * wPx - wPxS / 2f).roundToInt(), (p.y * density - scrollPx() - hPxS / 2f).roundToInt()) }
            .size(wDp, hDp)
            .then(if (!interactive) Modifier else if (!selected) Modifier
                // закреплён намертво: отлепляется только тройным тапом
                .pointerInput(Unit) {
                    var taps = 0
                    var last = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val up = waitForUpOrCancellation()
                        if (up == null || (up.position - down.position).getDistance() > viewConfiguration.touchSlop) taps = 0
                        else {
                            taps = if (up.uptimeMillis - last < 400L) taps + 1 else 1
                            last = up.uptimeMillis
                            if (taps == 3) { taps = 0; onSelect(cur.id) }
                        }
                    }
                }
            else Modifier.pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, rot ->
                        onChange(cur.id) { q ->
                            q.copy(x = (q.x + pan.x / wPx).coerceIn(0f, 1f), y = q.y + pan.y / density,
                                size = (q.size * zoom).coerceIn(30f, 900f), rot = q.rot + rot)
                        }
                    }
                })
    ) {
        Image(img.bmp, null, Modifier.fillMaxSize().graphicsLayer { rotationZ = cur.rot }, contentScale = ContentScale.Fit)
        if (selected) Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = cur.rot }
            .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)))
    }
}

/** Шторка «Стикеры заметки»: наклейки, внешнее оформление карточки, внутренний фон. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteStickerSheet(vm: EditorViewModel, st: EditorState, addY: Float, onAdded: (String) -> Unit, onDismiss: () -> Unit) {
    var mode by remember { mutableStateOf("main") }
    val ctx = LocalContext.current
    val ns = st.style
    val list by StickerStore.stickers.collectAsState()
    if (mode != "main") {
        StickerPickerSheet(onPick = { s ->
            StickerStore.markUsed(s.id)
            when (mode) {
                "add" -> {
                    // шторка остаётся открытой: можно набрать сколько угодно наклеек подряд
                    val n = ns.stickers.size
                    val id = vm.addSticker(s.id, addY + (n % 6) * 24f)
                    vm.updateSticker(id) { it.copy(x = 0.3f + 0.4f * ((n % 5) / 4f)) }
                    onAdded(id)
                    Toast.makeText(ctx, "Наклеек в заметке: ${n + 1}. Выберите ещё или закройте окно.", Toast.LENGTH_SHORT).show()
                }
                "frame" -> { vm.setFrame(s.id); mode = "main" }
                else -> { vm.setInnerBg(s.id); mode = "main" }
            }
        }, onDismiss = { mode = "main" })
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text("Стикеры заметки", style = MaterialTheme.typography.titleMedium) }
            item {
                Button(onClick = { mode = "add" }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.EmojiEmotions, null); Spacer(Modifier.width(8.dp)); Text("Добавить наклейку в заметку")
                }
                Text("Наклеек можно добавлять сколько угодно: окно выбора остаётся открытым. Двигайте, увеличивайте и поворачивайте двумя пальцами или кнопками внизу, лишнюю убирайте корзиной. Кнопка-булавка закрепляет стикер, тройной тап отлепляет.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (ns.stickers.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Наклеек в заметке: ${ns.stickers.size}", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                        TextButton(onClick = { vm.clearStickers() }) { Text("Убрать все") }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ns.stickers, key = { it.id }) { p ->
                            val s = list.firstOrNull { it.id == p.stickerId }
                            Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)).padding(4.dp)) {
                                if (s != null) StickerThumb(s, Modifier.fillMaxSize(), 200)
                                Icon(Icons.Outlined.Close, "Убрать", Modifier.align(Alignment.TopEnd).size(22.dp).clip(RoundedCornerShape(11.dp))
                                    .background(Color(0x99000000)).clickable { vm.removeSticker(p.id) }.padding(3.dp), tint = Color.White)
                            }
                        }
                    }
                }
            }
            item {
                Text("Внешнее оформление карточки", style = MaterialTheme.typography.labelSmall)
                Text("На главном экране карточка заметки примет форму выбранного стикера.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CurrentRow(list.firstOrNull { it.id == ns.frame }, onPick = { mode = "frame" }, onClear = { vm.setFrame(null) })
            }
            item {
                Text("Внутренний фон заметки", style = MaterialTheme.typography.labelSmall)
                Text("Сохраняется при смене фона, декора и вида заметки.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CurrentRow(list.firstOrNull { it.id == ns.innerBg }, onPick = { mode = "bg" }, onClear = { vm.setInnerBg(null) })
                if (ns.innerBg != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = ns.innerFit == "fit", onClick = { vm.setStyle { it.copy(innerFit = "fit") } }, label = { Text("Целиком") })
                        FilterChip(selected = ns.innerFit == "fill", onClick = { vm.setStyle { it.copy(innerFit = "fill") } }, label = { Text("Заполнить") })
                    }
                    Text("Прозрачность фона: ${(ns.innerAlpha * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(value = ns.innerAlpha, onValueChange = { v -> vm.setStyle { it.copy(innerAlpha = v) } }, valueRange = 0.1f..1f)
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun CurrentRow(s: Sticker?, onPick: () -> Unit, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)).padding(4.dp), contentAlignment = Alignment.Center) {
            if (s != null) StickerThumb(s, Modifier.fillMaxSize(), 200) else Icon(Icons.Outlined.Block, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) { Text(s?.name ?: "Не выбрано", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
        OutlinedButton(onClick = onPick) { Text("Выбрать") }
        if (s != null) TextButton(onClick = onClear) { Text("Убрать") }
    }
}
