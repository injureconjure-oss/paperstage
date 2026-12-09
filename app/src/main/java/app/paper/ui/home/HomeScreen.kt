package app.paper.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import app.paper.editor.NoteStyleJson
import app.paper.stickers.StickerImg
import app.paper.stickers.rememberStickerImg
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.paper.backgrounds.*
import app.paper.core.theme.LocalCardRadius
import app.paper.core.theme.LocalCardStyle
import app.paper.core.theme.LocalThemeSettings
import app.paper.ui.common.BgImage
import app.paper.ui.common.rememberBg
import app.paper.database.NoteEntity
import app.paper.notes.*
import app.paper.templates.Template
import app.paper.templates.TemplatesSheet
import app.paper.templates.TrackMarkersSheet
import androidx.compose.ui.platform.LocalContext
import app.paper.PaperApp
import app.paper.score.ScoreSettings
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.paper.stickers.StickerPickerSheet
import app.paper.stickers.StickerLayer
import app.paper.stickers.StickerStore
import app.paper.ui.common.UiPrefs
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: HomeViewModel, onOpen: (String) -> Unit, onTemplate: (Template) -> Unit = {}, onScore: () -> Unit = {}) {
    val s by vm.state.collectAsState()
    val folders by vm.folders.collectAsState()
    val tags by vm.tags.collectAsState()
    var showFolders by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var markerTpl by remember { mutableStateOf<Template?>(null) }
    val haptic = LocalHapticFeedback.current
    val ui = (LocalContext.current.applicationContext as PaperApp).ui
    var collage by remember { mutableStateOf(false) }
    var pickSticker by remember { mutableStateOf(false) }
    var selSticker by remember { mutableStateOf<String?>(null) }
    // сколько px прокручен список: считаем по тому, что список реально прокрутил (для стикеров, которые едут с заметками)
    val dens = LocalDensity.current.density
    var scrollAcc by remember { mutableFloatStateOf(0f) }
    val scrollConn = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                scrollAcc = (scrollAcc - consumed.y).coerceAtLeast(0f); return Offset.Zero
            }
        }
    }
    val gridState = rememberLazyStaggeredGridState()
    val listState = rememberLazyListState()
    LaunchedEffect(s.layout) {
        snapshotFlow { if (s.layout == Layout.GRID) gridState.canScrollBackward else listState.canScrollBackward }.collect { if (!it) scrollAcc = 0f }
    }
    BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(scrollConn)) {
        val boxW = maxWidth
        val boxH = maxHeight
        val scrolls = ui.homeStickersScroll
        val stickerLayer: @Composable () -> Unit = {
            StickerLayer(ui.homeStickers, { if (scrolls) scrollAcc else 0f }, selSticker, { selSticker = it },
                { id, f -> ui.editHomeStickers { l -> l.map { if (it.id == id) f(it) else it } } },
                { id -> ui.editHomeStickers { l -> l.filter { it.id != id } }; selSticker = null },
                Modifier.fillMaxSize(), interactive = collage,
                onDuplicate = { id ->
                    ui.homeStickers.firstOrNull { it.id == id }?.let { src ->
                        val nid = java.util.UUID.randomUUID().toString()
                        ui.editHomeStickers { l -> l + src.copy(id = nid, x = (src.x + 0.06f).coerceIn(0f, 1f), y = src.y + 24f) }
                        selSticker = nid
                    }
                })
        }
        // под карточками стикеры только в обычном режиме; в режиме коллажа они сверху, иначе их не потянуть
        if (ui.homeStickersBehind && !collage && ui.homeStickersOn) stickerLayer()
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { collage = !collage; selSticker = null }) {
                    Icon(Icons.Outlined.EmojiEmotions, "Стикеры на странице", tint = if (collage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { showTemplates = true }) { Icon(Icons.Outlined.LibraryAdd, "Шаблоны") }
                IconButton(onClick = { showFolders = true }) { Icon(Icons.Outlined.Folder, "Папки") }
                IconButton(onClick = vm::toggleDecorations) {
                    Icon(if (s.decorations) Icons.Outlined.Texture else Icons.Outlined.ViewAgenda, "Декор")
                }
                IconButton(onClick = vm::toggleDensity) { Icon(Icons.Outlined.UnfoldLess, "Плотность") }
                IconButton(onClick = vm::toggleLayout) {
                    Icon(if (s.layout == Layout.GRID) Icons.Outlined.ViewList else Icons.Outlined.GridView, "Вид")
                }
            }
            OutlinedTextField(
                value = s.query, onValueChange = vm::setQuery, singleLine = true,
                placeholder = { Text("Поиск по заметкам") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.folderId?.let { fid -> item { InputChip(selected = true, onClick = { vm.setFolder(null) }, label = { Text(folders.firstOrNull { it.id == fid }?.name ?: "Папка") },
                    leadingIcon = { Icon(Icons.Outlined.Folder, null, Modifier.size(16.dp)) }, trailingIcon = { Icon(Icons.Outlined.Close, "Сбросить", Modifier.size(16.dp)) }) } }
                items(Filter.values().toList()) { f ->
                    FilterChip(selected = s.filter == f, onClick = { vm.setFilter(f) }, label = { Text(f.title) })
                }
                items(tags, key = { it.id }) { t ->
                    FilterChip(selected = s.tagId == t.id, onClick = { vm.setTag(if (s.tagId == t.id) null else t.id) }, label = { Text("#" + t.name) })
                }
            }
            if (s.notes.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Пока нет заметок", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (s.layout == Layout.GRID) {
                LazyVerticalStaggeredGrid(
                    state = gridState, columns = StaggeredGridCells.Fixed(2), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalItemSpacing = 10.dp, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) { items(s.notes, key = { it.id }) { n -> NoteCard(n, s, onPin = { vm.togglePin(n); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }, onTrash = { vm.trash(n) }, onOpen = { onOpen(n.id) }) } }
            } else {
                LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(s.notes, key = { it.id }) { n -> NoteCard(n, s, onPin = { vm.togglePin(n); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }, onTrash = { vm.trash(n) }, onOpen = { onOpen(n.id) }) }
                }
            }
        }
        if (showFolders) FolderSheet(vm, folders, s.folderId) { showFolders = false }
        if (showTemplates) TemplatesSheet(onPick = { showTemplates = false; if (it.key == "fl_track") markerTpl = it else if (it.key == "score") onScore() else onTemplate(it) }, onDismiss = { showTemplates = false })
        markerTpl?.let { b -> TrackMarkersSheet(b, onDone = { markerTpl = null; onTemplate(it) }, onDismiss = { markerTpl = null }) }
        // стикеры-коллаж поверх заметок; в обычном режиме не ловят нажатия, в режиме коллажа двигаются
        if ((ui.homeStickersOn && !ui.homeStickersBehind) || collage) stickerLayer()
        if (collage) {
            Surface(Modifier.align(Alignment.TopCenter).padding(top = 8.dp), shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = .96f), shadowElevation = 6.dp) {
                Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pickSticker = true }) { Icon(Icons.Outlined.AddReaction, null); Spacer(Modifier.width(6.dp)); Text("Стикер") }
                    if (ui.homeStickers.isNotEmpty()) TextButton(onClick = { ui.editHomeStickers { emptyList() }; selSticker = null }) { Text("Убрать все") }
                    TextButton(onClick = { collage = false; selSticker = null }) { Text("Готово") }
                }
            }
        }
        if (pickSticker) StickerPickerSheet(onPick = { st ->
            StickerStore.markUsed(st.id)
            selSticker = ui.addHomeSticker(st.id, 220f + (if (scrolls) scrollAcc / dens else 0f))
            pickSticker = false
        }, onDismiss = { pickSticker = false })
        // две кнопки: «Партитура» слева, «Новая» справа; долгое нажатие и перетаскивание переносит, место запоминается
        if (!collage) {
            MovableFab(ui, "score", true, boxW, boxH, Modifier.align(Alignment.BottomStart)) {
                ScoreFab(onClick = { onScore(); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) })
            }
            MovableFab(ui, "new", false, boxW, boxH, Modifier.align(Alignment.BottomEnd)) {
                ExtendedFloatingActionButton(
                    onClick = { vm.newNote(onOpen); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    icon = { Icon(Icons.Outlined.Edit, null) }, text = { Text("Новая") },
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}

/** Обёртка для кнопки, которую можно переставить: долгое нажатие, потом тянуть. Положение хранится в настройках. */
@Composable
private fun MovableFab(ui: UiPrefs, key: String, atStart: Boolean, boxW: Dp, boxH: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dx by remember(key, ui.fabVer) { mutableFloatStateOf(ui.fabPos(key).first) }
    var dy by remember(key, ui.fabVer) { mutableFloatStateOf(ui.fabPos(key).second) }
    val padPx = with(density) { 20.dp.toPx() }
    val wPx = with(density) { boxW.toPx() }
    val hPx = with(density) { boxH.toPx() }
    // исходный угол: от него считается сдвиг
    val baseX = if (atStart) padPx else wPx - size.width - padPx
    val baseY = hPx - size.height - padPx
    val minX = -baseX; val maxX = wPx - size.width - baseX
    val topInset = WindowInsets.statusBars.getTop(density).toFloat()
    val minY = -baseY + topInset; val maxY = hPx - size.height - baseY
    val ox = if (size.width > 0) dx.coerceIn(minOf(minX, maxX), maxOf(minX, maxX)) else dx
    val oy = if (size.height > 0) dy.coerceIn(minOf(minY, maxY), maxOf(minY, maxY)) else dy
    Box(
        modifier.padding(20.dp).offset { IntOffset(ox.roundToInt(), oy.roundToInt()) }.onSizeChanged { size = it }
            .pointerInput(key, ui.fabVer, wPx, hPx, size) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragEnd = { ui.setFabPos(key, dx, dy) },
                    onDragCancel = { ui.setFabPos(key, dx, dy) },
                    onDrag = { change, drag ->
                        change.consume()
                        dx = (dx + drag.x).coerceIn(minOf(minX, maxX), maxOf(minX, maxX))
                        dy = (dy + drag.y).coerceIn(minOf(minY, maxY), maxOf(minY, maxY))
                    }
                )
            }
    ) { content() }
}

/** Маленькая карточка в углу: выглядит как заметка с фоном партитуры. Нажатие создаёт новую партитуру. */
@Composable
private fun ScoreFab(onClick: () -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val r = LocalCardRadius.current.dp
    val bg = rememberBg("score", remember { ScoreSettings.bgId(app) })
    val text = if (bg == null || bg.isDark) Color(0xFFF2EEE6) else Color(0xFF211C16)
    Box(
        Modifier.width(132.dp).height(64.dp).clip(RoundedCornerShape(r)).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(r)).clickable(onClick = onClick)
    ) {
        if (bg != null) BgImage(bg, Modifier.matchParentSize())
        if (bg != null && bg.isDark) Box(Modifier.matchParentSize().background(Color(0x59000000)))
        Row(Modifier.align(Alignment.Center).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.MusicNote, null, tint = text, modifier = Modifier.size(22.dp))
            Text("Партитура", style = MaterialTheme.typography.titleMedium, color = text, maxLines = 2)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCard(n: NoteEntity, s: HomeState, onPin: () -> Unit, onTrash: () -> Unit, onOpen: () -> Unit) {
    // внешнее оформление: стикер вместо обычной карточки (пропорции стикера не меняются)
    val frameId = remember(n.styleJson) { NoteStyleJson.decode(n.styleJson).frame }
    val frameImg = rememberStickerImg(frameId, 700)
    if (frameImg != null) { FramedNoteCard(n, s, frameImg, onPin, onTrash, onOpen); return }
    val r = LocalCardRadius.current.dp
    val bg = rememberBg(n.id, n.backgroundId)
    val plain = MaterialTheme.colorScheme.surfaceVariant
    val useTexture = s.decorations && bg != null
    val text = if (useTexture) Contrast.ensure(bg!!.defaultText, if (bg.isDark) Color(0xFF222222) else Color(0xFFEEEEEE))
               else MaterialTheme.colorScheme.onSurface
    val pad = if (s.density == Density.COMPACT) 10.dp else 16.dp
    var menu by remember { mutableStateOf(false) }
    val ui = (LocalContext.current.applicationContext as PaperApp).ui
    val showTitle = ui.cardTitle; val showText = ui.cardText; val showDate = ui.cardDate
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(r)).background(if (LocalCardStyle.current == "OUTLINED") Color.Transparent else plain)
            .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(r))
            .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
    ) {
        if (useTexture) BgImage(bg!!, Modifier.matchParentSize())
        Column(Modifier.padding(pad)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showTitle) Text(n.title.ifBlank { "Без названия" }, style = MaterialTheme.typography.titleMedium, color = text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
                if (n.kind == "score") Icon(Icons.Outlined.MusicNote, null, tint = text, modifier = Modifier.padding(end = 6.dp).size(16.dp))
                n.labelColor?.let { Box(Modifier.padding(end = 6.dp).size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(it))) }
                if (n.locked) Icon(Icons.Outlined.Lock, null, tint = text, modifier = Modifier.size(16.dp))
                if (n.favorite) Icon(Icons.Outlined.Star, null, tint = text, modifier = Modifier.size(16.dp))
                if (n.pinned) Icon(Icons.Outlined.PushPin, null, tint = text, modifier = Modifier.size(16.dp))
            }
            if (showText && n.locked) {
                Spacer(Modifier.height(4.dp))
                Text("Заметка защищена", style = MaterialTheme.typography.bodyMedium, color = text.copy(alpha = .6f))
            } else if (showText && n.preview.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(n.preview, style = MaterialTheme.typography.bodyMedium, color = text.copy(alpha = .8f),
                    maxLines = if (s.density == Density.COMPACT) 2 else 5, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (showDate) Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(n.updatedAt)),
                    style = MaterialTheme.typography.labelSmall, color = text.copy(alpha = .6f), modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
                if (n.hasImages) Icon(Icons.Outlined.Image, null, tint = text.copy(.6f), modifier = Modifier.size(14.dp))
                if (n.hasVideo) Icon(Icons.Outlined.Videocam, null, tint = text.copy(.6f), modifier = Modifier.size(14.dp))
                if (n.hasAudio) Icon(Icons.Outlined.Mic, null, tint = text.copy(.6f), modifier = Modifier.size(14.dp))
                if (n.hasChecklist) Icon(Icons.Outlined.CheckBox, null, tint = text.copy(.6f), modifier = Modifier.size(14.dp))
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(if (n.pinned) "Открепить" else "Закрепить") }, onClick = { menu = false; onPin() })
            DropdownMenuItem(text = { Text("В корзину") }, onClick = { menu = false; onTrash() })
        }
    }
}

/** Карточка заметки в форме стикера: картинка целиком, текст внутри неё. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FramedNoteCard(n: NoteEntity, s: HomeState, img: StickerImg, onPin: () -> Unit, onTrash: () -> Unit, onOpen: () -> Unit) {
    val text = if (img.dark) Color(0xFFF2EEE6) else Color(0xFF211C16)
    val compact = s.density == Density.COMPACT
    var menu by remember { mutableStateOf(false) }
    val ui = (LocalContext.current.applicationContext as PaperApp).ui
    val showTitle = ui.frameTitle; val showText = ui.frameText; val showDate = ui.frameDate
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = minOf(maxWidth / img.aspect, if (compact) 170.dp else 230.dp)
        val w = h * img.aspect
        Box(Modifier.align(Alignment.Center).size(w, h).combinedClickable(onClick = onOpen, onLongClick = { menu = true })) {
            Image(img.bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Column(Modifier.fillMaxSize().padding(horizontal = w * 0.15f, vertical = h * 0.17f).clipToBounds()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showTitle) Text(n.title.ifBlank { "Без названия" }, style = MaterialTheme.typography.titleSmall, color = text,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                    if (n.locked) Icon(Icons.Outlined.Lock, null, tint = text, modifier = Modifier.size(14.dp))
                    if (n.favorite) Icon(Icons.Outlined.Star, null, tint = text, modifier = Modifier.size(14.dp))
                    if (n.pinned) Icon(Icons.Outlined.PushPin, null, tint = text, modifier = Modifier.size(14.dp))
                }
                if (showText && n.locked) Text("Заметка защищена", style = MaterialTheme.typography.bodySmall, color = text.copy(alpha = .6f))
                else if (showText && n.preview.isNotBlank()) Text(n.preview, style = MaterialTheme.typography.bodySmall, color = text.copy(alpha = .85f),
                    maxLines = if (compact) 1 else 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f, fill = true))
                if (showDate) Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(n.updatedAt)), style = MaterialTheme.typography.labelSmall, color = text.copy(alpha = .6f))
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(if (n.pinned) "Открепить" else "Закрепить") }, onClick = { menu = false; onPin() })
                DropdownMenuItem(text = { Text("В корзину") }, onClick = { menu = false; onTrash() })
            }
        }
    }
}
