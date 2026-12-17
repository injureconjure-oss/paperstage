package app.paper.editor

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import app.paper.media.*
import app.paper.ui.common.*
import kotlinx.coroutines.launch
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.paper.backgrounds.*
import app.paper.capture.CaptureActivity
import app.paper.capture.OpenEditor
import app.paper.draw.DrawingStore
import app.paper.stickers.*
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: EditorViewModel, startAction: String?, onActionDone: () -> Unit, onBack: () -> Unit, onDraw: (String) -> Unit) {
    val st by vm.state.collectAsState()
    val ns = st.style
    val bg = if (ns.decor) rememberBg(vm.noteId, st.backgroundId) else null
    // внутренний фон-стикер: не зависит от «декоративного фона», типа и вида заметки
    val innerImg = rememberStickerImg(ns.innerBg, 1100)
    val surface = MaterialTheme.colorScheme.background
    val bgColor = if (innerImg != null) (if (innerImg.dark) Color(0xFF222222) else Color(0xFFEEEEEE))
                  else if (bg == null) surface else if (bg.isDark) Color(0xFF222222) else Color(0xFFEEEEEE)
    val autoColor = if (innerImg != null) Contrast.ensure(if (innerImg.dark) Color(0xFFF2EEE6) else Color(0xFF211C16), bgColor)
                    else if (bg == null) MaterialTheme.colorScheme.onSurface else Contrast.ensure(bg.defaultText, bgColor)
    val textColor = ns.color?.let { Contrast.ensure(Color(it), bgColor) } ?: autoColor
    var sheet by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf(false) }
    var autoRec by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var linkDialog by remember { mutableStateOf(false) }
    var stickerSheet by remember { mutableStateOf(false) }
    var selectedSticker by remember { mutableStateOf<String?>(null) }
    val scrollHolder = remember { arrayOfNulls<State<Float>>(1) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun importAll(uris: List<Uri>, cleanup: File? = null) {
        scope.launch {
            uris.forEach { u ->
                val m = withContext(Dispatchers.IO) { runCatching { AttachmentStore.importUri(ctx, vm.noteId, u) }.getOrNull() }
                if (m != null) vm.insertAttachment(m)
            }
            cleanup?.delete()
        }
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { importAll(it) }
    val pickVideos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { importAll(it) }
    val pickDocs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importAll(it) }
    var camFile by remember { mutableStateOf<File?>(null) }
    val takePic = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        camFile?.let { f -> if (ok) importAll(listOf(FileProvider.getUriForFile(ctx, "app.paper.files", f)), f) else f.delete() }
    }
    val recVid = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok ->
        camFile?.let { f -> if (ok) importAll(listOf(FileProvider.getUriForFile(ctx, "app.paper.files", f)), f) else f.delete() }
    }
    fun tmp(ext: String) = File(ctx.cacheDir, "capture").apply { mkdirs() }.let { File(it, "cap_${System.currentTimeMillis()}.$ext") }
    fun safe(f: () -> Unit) { try { f() } catch (e: Exception) { Toast.makeText(ctx, "Не удалось открыть: ${e.javaClass.simpleName} ${e.message}", Toast.LENGTH_LONG).show() } }
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importAll(it) }
    val media = MediaActions(
        pickImage = { safe { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        camera = { safe { val f = tmp("jpg"); camFile = f; takePic.launch(FileProvider.getUriForFile(ctx, "app.paper.files", f)) } },
        pickVideo = { safe { pickVideos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) } },
        recordVideo = { safe { val f = tmp("mp4"); camFile = f; recVid.launch(FileProvider.getUriForFile(ctx, "app.paper.files", f)) } },
        mic = { recorder = true },
        attach = { safe { pickDocs.launch(arrayOf("*/*")) } },
        pickAudio = { safe { pickAudio.launch(arrayOf("audio/*", "application/ogg", "application/x-flac")) } },
        capture = { safe { vm.flush(); ctx.startActivity(CaptureActivity.createIntent(ctx, vm.noteId)) } }
    )
    // запись из «Захвата» сервис кладёт прямо в базу, если эта заметка не открыта в редакторе
    DisposableEffect(vm.noteId) {
        OpenEditor.noteId = vm.noteId
        onDispose { if (OpenEditor.noteId == vm.noteId) OpenEditor.noteId = null }
    }
    val pending by RecorderState.pending.collectAsState()
    LaunchedEffect(pending, st.loaded) {
        if (st.loaded) pending.filter { it.noteId == vm.noteId }.forEach { vm.insertAttachment(it); RecorderState.consume(it.id) }
    }
    // готовые расшифровки записей этой заметки (в том числе те, что закончились, пока она была закрыта)
    val transcribed by Transcriber.ready.collectAsState()
    LaunchedEffect(transcribed, st.loaded) {
        if (st.loaded) st.blocks.filter { it.type == BT.AUDIO }.forEach { b ->
            val id = b.attachmentId ?: return@forEach
            Transcriber.take(ctx, vm.noteId, id)?.let { vm.insertTranscript(id, it) }
        }
    }
    val rec by RecorderState.state.collectAsState()
    LaunchedEffect(st.loaded, startAction) {
        if (st.loaded && startAction != null) {
            when (startAction) {
                "AUDIO" -> recorder = true
                "REC" -> { autoRec = true; recorder = true }
                "PHOTO" -> media.camera()
                "CHECKLIST" -> { vm.setType(BT.CHECK); st.blocks.firstOrNull()?.let { vm.focusBlock(it.id, 0) } }
                "GALLERY" -> media.pickImage()
                "LINK" -> linkDialog = true
                "MONEY" -> st.blocks.firstOrNull { it.type == BT.MONEY }?.let { vm.focusBlock(it.id, 0) }
            }
            onActionDone()
        }
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE || e == Lifecycle.Event.ON_STOP) vm.flush() }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o); vm.flush() }
    }
    BackHandler { vm.closeAndCleanup(); onBack() }

    val numbers = remember(st.blocks) {
        var n = 0; st.blocks.map { if (it.type == BT.NUMBER) ++n else { n = 0; 0 } }
    }
    val totals = remember(st.blocks) { Money.totals(st.blocks.map { Money.Item(it.type, it.text, it.checked) }) }
    val audioOf = remember(st.blocks) {
        var last: String? = null
        st.blocks.map { b -> if (b.type == BT.AUDIO || b.type == BT.VIDEO) last = b.id else if (b.type != BT.TIMENOTE) last = null; if (b.type == BT.TIMENOTE) last else null }
    }
    val words = remember(st.blocks, st.title) {
        (st.blocks.filter { it.type in BT.TEXT }.map { it.text } + st.title).sumOf { t -> t.split(Regex("\\s+")).count { it.isNotBlank() } }
    }
    val chars = remember(st.blocks, st.title) { st.blocks.filter { it.type in BT.TEXT }.sumOf { it.text.length } + st.title.length }

    Box(Modifier.fillMaxSize().background(surface)) {
        if (bg != null) {
            BgImage(bg, Modifier.matchParentSize())
            if (bg.busy) Box(Modifier.matchParentSize().background(if (bg.isDark) Color(0x66000000) else Color(0x80FFFFFF)))
            if (ns.dim > 0f) Box(Modifier.matchParentSize().background((if (bg.isDark) Color.Black else Color.White).copy(alpha = ns.dim)))
        }
        if (innerImg != null) Image(innerImg.bmp, null, Modifier.matchParentSize(), contentScale = if (ns.innerFit == "fill") ContentScale.Crop else ContentScale.Fit, alpha = ns.innerAlpha)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.closeAndCleanup(); onBack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", tint = textColor) }
                Column(Modifier.weight(1f)) {
                    Text(if (st.saving) "Сохранение…" else "Сохранено", color = textColor.copy(.7f), style = MaterialTheme.typography.labelSmall)
                    Text("$words сл. · $chars симв.", color = textColor.copy(.5f), style = MaterialTheme.typography.labelSmall)
                }
                if (rec.status != RecorderState.Status.IDLE && rec.noteId == vm.noteId)
                    TextButton(onClick = { recorder = true }) { Text("● ${fmtTime(rec.elapsedMs)}", color = Color(0xFFC0392B)) }
                if (bg != null) IconButton(onClick = { vm.setStyle { s -> s.copy(dim = if (s.dim > 0f) 0f else 0.5f) } }) {
                    Icon(Icons.Outlined.BrightnessMedium, "Затемнить фон", tint = if (ns.dim > 0f) MaterialTheme.colorScheme.primary else textColor)
                }
                IconButton(onClick = { options = true }) { Icon(Icons.Outlined.MoreVert, "Параметры", tint = textColor) }
                IconButton(onClick = { stickerSheet = true }) { Icon(Icons.Outlined.EmojiEmotions, "Стикеры", tint = if (ns.stickers.isNotEmpty() || ns.innerBg != null || ns.frame != null) MaterialTheme.colorScheme.primary else textColor) }
                IconButton(onClick = { sheet = true }) { Icon(Icons.Outlined.Palette, "Фон", tint = textColor) }
            }
            if (!st.loaded) {
                Box(Modifier.weight(1f).fillMaxWidth()) { }
            } else {
                val titleFocus = remember { FocusRequester() }
                var askedTitle by remember { mutableStateOf(false) }
                LaunchedEffect(st.loaded) {
                    val fresh = st.title.isEmpty() && st.blocks.size == 1 && st.blocks[0].text.isEmpty() && st.focus == null
                    if (fresh && !askedTitle) { askedTitle = true; try { titleFocus.requestFocus() } catch (_: Exception) {} }
                }
                // «стекло»: полупрозрачная подложка под текстом, когда фон-картинка мешает читать
                val glass = if (bg != null && ns.panel > 0f)
                    Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(20.dp))
                        .background((if (bg.isDark) Color(0xFF101010) else Color(0xFFFAFAFA)).copy(alpha = ns.panel))
                else Modifier
                val listState = rememberLazyListState()
                val itemH = remember { mutableMapOf<Int, Int>() }
                // прокрутка в px: высоты уже виденных блоков запоминаются, чтобы наклейки двигались вместе с текстом
                val scrollPxState = remember {
                    derivedStateOf {
                        val info = listState.layoutInfo
                        info.visibleItemsInfo.forEach { itemH[it.index] = it.size }
                        val first = listState.firstVisibleItemIndex
                        val avg = if (itemH.isEmpty()) 0f else itemH.values.sum().toFloat() / itemH.size
                        var sum = 0f
                        for (i in 0 until first) sum += (itemH[i] ?: avg.toInt()).toFloat()
                        sum + listState.firstVisibleItemScrollOffset
                    }
                }
                scrollHolder[0] = scrollPxState
                Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize().then(glass), state = listState, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                    item {
                        BasicTextField(
                            value = st.title, onValueChange = vm::setTitle,
                            textStyle = TextStyle(color = textColor, fontSize = 30.sp, lineHeight = 38.sp, fontFamily = ns.family(), fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(textColor),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { st.blocks.firstOrNull()?.let { vm.focusBlock(it.id, 0) } }),
                            decorationBox = { inner -> Box { if (st.title.isEmpty()) Text("Заголовок", color = textColor.copy(.35f), fontSize = 30.sp, fontFamily = ns.family()); inner() } },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).focusRequester(titleFocus)
                        )
                    }
                    itemsIndexed(st.blocks, key = { _, b -> b.id }) { i, b ->
                        BlockRow(b, numbers[i], if (st.focus?.id == b.id) st.focus else null, vm, textColor, vm.noteId, hint = st.blocks.size == 1, onDraw = onDraw, ns = ns, total = totals.getOrNull(i), audioId = audioOf.getOrNull(i))
                    }
                    item { Spacer(Modifier.height(160.dp)) }
                }
                if (ns.stickers.isNotEmpty()) StickerLayer(ns.stickers, { scrollPxState.value }, selectedSticker, { selectedSticker = it },
                    { id, f -> vm.updateSticker(id, f) }, { id -> vm.removeSticker(id); selectedSticker = null }, Modifier.matchParentSize(),
                    onDuplicate = { id -> vm.duplicateSticker(id)?.let { selectedSticker = it } })
                }
            }
            Toolbar(vm, st, textColor, media, onDraw = { onDraw("") }, onLink = { linkDialog = true })
        }
    }

    if (linkDialog) LinkDialog(null, { linkDialog = false }) { d -> vm.insertLink(d.url, d.title); linkDialog = false }
    if (recorder) RecorderSheet(vm.noteId, autoRec) { recorder = false; autoRec = false }
    if (options) NoteOptionsSheet(vm, { options = false }, { options = false; history = true }, { options = false; onBack() })
    if (history) VersionsSheet(vm) { history = false }
    if (sheet) StyleSheet(vm, st) { sheet = false }
    if (stickerSheet) NoteStickerSheet(vm, st, (scrollHolder[0]?.value ?: 0f) / ctx.resources.displayMetrics.density + 140f, { selectedSticker = it }) { stickerSheet = false }
}

private fun styled(text: String, spans: List<Span>): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach {
        val s = it.s.coerceIn(0, text.length); val e = it.e.coerceIn(0, text.length)
        if (e > s) addStyle(when (it.t) {
            'B' -> SpanStyle(fontWeight = FontWeight.Bold)
            'I' -> SpanStyle(fontStyle = FontStyle.Italic)
            'U' -> SpanStyle(textDecoration = TextDecoration.Underline)
            else -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        }, s, e)
    }
}

@Composable
private fun BlockRow(b: EBlock, number: Int, focusReq: FocusReq?, vm: EditorViewModel, color: Color, noteId: String, hint: Boolean, onDraw: (String) -> Unit, ns: NoteStyle, total: Money.Total?, audioId: String?) {
    when (b.type) {
        BT.DIVIDER -> Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f), color = color.copy(.4f))
            IconButton(onClick = { vm.removeBlock(b.id) }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = color.copy(.5f), modifier = Modifier.size(16.dp)) }
        }
        BT.DRAWING -> DrawingRow(b, noteId, color, vm, onDraw)
        BT.LINK -> LinkBlock(b, color, vm)
        BT.MONEY -> MoneyRow(b, focusReq, vm, color, ns)
        BT.TOTAL -> TotalRow(b, total, color, vm)
        BT.STAFF -> StaffBlock(b, color, vm)
        BT.TIMENOTE -> TimeNoteRow(b, audioId, vm, color, ns)
        BT.IMAGE, BT.VIDEO, BT.AUDIO, BT.FILE -> AttachmentBlock(b.id, b.type, b.attachmentId, b.text, noteId, color, vm)
        else -> TextRow(b, number, focusReq, vm, color, hint, ns)
    }
}

@Composable
private fun TextRow(b: EBlock, number: Int, focusReq: FocusReq?, vm: EditorViewModel, color: Color, hint: Boolean, ns: NoteStyle) {
    val checkedAlpha = if (b.type == BT.CHECK && b.checked) .5f else 1f
    val base = TextStyle(color = color.copy(alpha = checkedAlpha), fontSize = ns.size.sp, lineHeight = (ns.size * ns.spacing).sp, fontFamily = ns.family(), textAlign = ns.textAlign())
    val style = when (b.type) {
        BT.HEADING -> base.copy(fontSize = (ns.size * 1.45f).sp, lineHeight = (ns.size * 1.45f * 1.3f).sp, fontWeight = FontWeight.SemiBold)
        BT.QUOTE -> base.copy(fontStyle = FontStyle.Italic, color = color.copy(.8f))
        else -> base
    }
    var tfv by remember(b.id) { mutableStateOf(TextFieldValue(b.text, TextRange(b.text.length))) }
    LaunchedEffect(b.text) { if (tfv.text != b.text) tfv = TextFieldValue(b.text, TextRange(tfv.selection.end.coerceAtMost(b.text.length))) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(focusReq) {
        if (focusReq != null) {
            tfv = TextFieldValue(b.text, TextRange(focusReq.pos.coerceIn(0, b.text.length)))
            try { fr.requestFocus() } catch (_: Exception) {}
            vm.consumeFocus()
        }
    }
    val vt = remember(b.spans) { VisualTransformation { t -> TransformedText(styled(t.text, b.spans), OffsetMapping.Identity) } }
    val rowMod = if (b.type == BT.QUOTE) Modifier.fillMaxWidth().drawBehind { drawRect(color.copy(.5f), size = Size(3.dp.toPx(), size.height)) }.padding(start = 14.dp)
                 else Modifier.fillMaxWidth()
    Row(rowMod.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        when (b.type) {
            BT.BULLET -> Text("•", style = style, modifier = Modifier.width(22.dp))
            BT.NUMBER -> Text("$number.", style = style, modifier = Modifier.width(30.dp))
            BT.CHECK -> {
                Icon(if (b.checked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, "Задача", tint = color,
                    modifier = Modifier.padding(top = 2.dp, end = 8.dp).size(24.dp).clickable { vm.toggleCheck(b.id) })
            }
        }
        BasicTextField(
            value = tfv,
            onValueChange = { nv -> tfv = nv; vm.onText(b.id, nv.text, nv.selection.start, nv.selection.end) },
            textStyle = style, cursorBrush = SolidColor(color), visualTransformation = vt,
            decorationBox = { inner -> Box { if (hint && b.text.isEmpty()) Text("Начните писать…", style = style.copy(color = color.copy(.35f))); inner() } },
            modifier = Modifier.weight(1f).focusRequester(fr)
                .onFocusChanged { if (it.isFocused) vm.setActive(b.id, tfv.selection.start, tfv.selection.end) }
                .onPreviewKeyEvent { e ->
                    if (e.key == Key.Backspace && e.type == KeyEventType.KeyDown && tfv.selection.collapsed && tfv.selection.start == 0) { vm.backspaceAtStart(b.id); true } else false
                }
        )
    }
}

/** Строка «название — сумма». Сумма понимает 10к, 1,5к, 2 500 и простые выражения (100*3+50). Enter в сумме создаёт следующую строку. */
@Composable
private fun MoneyRow(b: EBlock, focusReq: FocusReq?, vm: EditorViewModel, color: Color, ns: NoteStyle) {
    val row = remember(b.text) { Money.parse(b.text) }
    var name by remember(b.id) { mutableStateOf(row.name) }
    var amount by remember(b.id) { mutableStateOf(row.amount) }
    LaunchedEffect(b.text) {
        if (Money.Row(name, amount).encode() != Money.parse(b.text).encode()) { val r = Money.parse(b.text); name = r.name; amount = r.amount }
    }
    val nameFr = remember { FocusRequester() }
    val amtFr = remember { FocusRequester() }
    LaunchedEffect(focusReq) {
        if (focusReq != null) { try { nameFr.requestFocus() } catch (_: Exception) {}; vm.consumeFocus() }
    }
    val base = TextStyle(color = color.copy(alpha = if (b.checked) .5f else 1f), fontSize = ns.size.sp, fontFamily = ns.family())
    val bad = amount.isNotBlank() && Money.value(amount) == null
    val amountStyle = base.copy(textAlign = TextAlign.End, color = if (bad) Color(0xFFC0392B) else base.color)
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (b.checked) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, "Оплачено / куплено", tint = color,
            modifier = Modifier.size(24.dp).clickable { vm.toggleCheck(b.id) })
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = name, onValueChange = { name = it; vm.setCaption(b.id, Money.Row(name, amount).encode()) },
            textStyle = base, cursorBrush = SolidColor(color), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { try { amtFr.requestFocus() } catch (_: Exception) {} }),
            decorationBox = { inner -> Box { if (name.isEmpty()) Text("Название", style = base.copy(color = color.copy(.35f))); inner() } },
            modifier = Modifier.weight(1f).focusRequester(nameFr)
        )
        BasicTextField(
            value = amount, onValueChange = { amount = it; vm.setCaption(b.id, Money.Row(name, amount).encode()) },
            textStyle = amountStyle, cursorBrush = SolidColor(color), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { vm.insertMoney(b.id) }),
            decorationBox = { inner -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { if (amount.isEmpty()) Text("0", style = amountStyle.copy(color = color.copy(.35f))); inner() } },
            modifier = Modifier.width(112.dp).focusRequester(amtFr)
        )
        IconButton(onClick = { vm.removeBlock(b.id) }, Modifier.size(32.dp)) {
            Icon(Icons.Outlined.Close, "Удалить", tint = color.copy(.5f), modifier = Modifier.size(16.dp))
        }
    }
    HorizontalDivider(color = color.copy(.12f))
}

/** Мысль с таймкодом под аудиозаписью. Тап по времени перематывает запись на это место. */
@Composable
private fun TimeNoteRow(b: EBlock, audioId: String?, vm: EditorViewModel, color: Color, ns: NoteStyle) {
    val parsed = remember(b.text) { TimeNote.parse(b.text) }
    val ms = parsed.first
    var text by remember(b.id) { mutableStateOf(parsed.second) }
    LaunchedEffect(b.text) { val p = TimeNote.parse(b.text).second; if (p != text) text = p }
    val accent = MaterialTheme.colorScheme.primary
    val style = TextStyle(color = color, fontSize = ns.size.sp, fontFamily = ns.family())
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 2.dp, bottom = 2.dp).clip(RoundedCornerShape(12.dp))
        .background(accent.copy(alpha = .10f)).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(fmtTime(ms), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = accent,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(accent.copy(alpha = .15f))
                .clickable(enabled = audioId != null) { audioId?.let { PlayerBus.seek.tryEmit(it to ms) } }.padding(horizontal = 8.dp, vertical = 3.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = text, onValueChange = { text = it; vm.setCaption(b.id, TimeNote.encode(ms, it)) },
            textStyle = style, cursorBrush = SolidColor(color),
            decorationBox = { inner -> Box { if (text.isEmpty()) Text("Мысль…", style = style.copy(color = color.copy(.35f))); inner() } },
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = { vm.removeBlock(b.id) }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = color.copy(.5f), modifier = Modifier.size(16.dp)) }
    }
}

/** «Итого» по строкам сумм выше (до предыдущего «Итого»). Отмеченные строки считаются оплаченными. */
@Composable
private fun TotalRow(b: EBlock, total: Money.Total?, color: Color, vm: EditorViewModel) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(shape).background(accent.copy(alpha = .12f)).border(1.dp, accent.copy(alpha = .35f), shape)
        .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Итого", color = color.copy(.65f), fontSize = 13.sp)
            Text(Money.format(total?.all ?: 0.0), color = color, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            if (total != null && total.anyPaid)
                Text("Оплачено ${Money.format(total.paid)} · осталось ${Money.format(total.open)}", color = color.copy(.65f), fontSize = 13.sp)
        }
        IconButton(onClick = { vm.removeBlock(b.id) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = color.copy(.55f), modifier = Modifier.size(17.dp)) }
    }
}

@Composable
private fun DrawingRow(b: EBlock, noteId: String, color: Color, vm: EditorViewModel, onDraw: (String) -> Unit) {
    val ctx = LocalContext.current
    val attId = b.attachmentId ?: return
    val file = DrawingStore.pngFile(ctx, noteId, attId)
    val bmp by produceState<ImageBitmap?>(null, file.path, file.lastModified()) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(12.dp))
        .border(0.5.dp, color.copy(.3f), RoundedCornerShape(12.dp)).clickable { onDraw(attId) }) {
        val bm = bmp
        if (bm != null) Image(bm, "Рисунок", Modifier.fillMaxWidth().aspectRatio(bm.width.toFloat() / bm.height), contentScale = ContentScale.FillWidth)
        else Box(Modifier.fillMaxWidth().height(160.dp))
        Row(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
            SmallBtn(Icons.Outlined.ArrowUpward) { vm.move(b.id, -1) }
            SmallBtn(Icons.Outlined.ArrowDownward) { vm.move(b.id, 1) }
            SmallBtn(Icons.Outlined.Delete) { vm.removeBlock(b.id) }
        }
    }
}

@Composable
private fun SmallBtn(icon: ImageVector, onClick: () -> Unit) {
    Box(Modifier.padding(2.dp).size(30.dp).clip(RoundedCornerShape(15.dp)).background(Color(0x99000000)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

class MediaActions(val pickImage: () -> Unit, val camera: () -> Unit, val pickVideo: () -> Unit, val recordVideo: () -> Unit, val mic: () -> Unit, val attach: () -> Unit, val pickAudio: () -> Unit, val capture: () -> Unit = {})

@Composable
private fun Toolbar(vm: EditorViewModel, st: EditorState, color: Color, media: MediaActions, onDraw: () -> Unit, onLink: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .94f), tonalElevation = 0.dp, shadowElevation = 4.dp) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TB(Icons.Outlined.Undo, "Отменить", enabled = st.canUndo) { vm.undo() }
            TB(Icons.Outlined.Redo, "Повторить", enabled = st.canRedo) { vm.redo() }
            TB(Icons.Outlined.FormatBold, "Жирный") { vm.toggleStyle('B') }
            TB(Icons.Outlined.FormatItalic, "Курсив") { vm.toggleStyle('I') }
            TB(Icons.Outlined.FormatUnderlined, "Подчёркнутый") { vm.toggleStyle('U') }
            TB(Icons.Outlined.FormatStrikethrough, "Зачёркнутый") { vm.toggleStyle('S') }
            TB(Icons.Outlined.Title, "Заголовок") { vm.setType(BT.HEADING) }
            TB(Icons.Outlined.FormatListBulleted, "Список") { vm.setType(BT.BULLET) }
            TB(Icons.Outlined.FormatListNumbered, "Нумерованный") { vm.setType(BT.NUMBER) }
            TB(Icons.Outlined.CheckBox, "Чек-лист") { vm.setType(BT.CHECK) }
            TB(Icons.Outlined.FormatQuote, "Цитата") { vm.setType(BT.QUOTE) }
            TB(Icons.Outlined.HorizontalRule, "Разделитель") { vm.insertDivider() }
            TB(Icons.Outlined.Link, "Ссылка", onClick = onLink)
            TB(Icons.Outlined.Payments, "Сумма") { vm.insertMoney() }
            TB(Icons.Outlined.Calculate, "Итого") { vm.insertTotal() }
            TB(Icons.Outlined.MusicNote, "Нотный стан") { vm.insertStaff() }
            TB(Icons.Outlined.Brush, "Рисовать", onClick = onDraw)
            TB(Icons.Outlined.Image, "Фото из галереи") { media.pickImage() }
            TB(Icons.Outlined.PhotoCamera, "Камера") { media.camera() }
            TB(Icons.Outlined.VideoLibrary, "Видео из галереи") { media.pickVideo() }
            TB(Icons.Outlined.Videocam, "Снять видео") { media.recordVideo() }
            TB(Icons.Outlined.Mic, "Диктофон") { media.mic() }
            TB(Icons.Outlined.LibraryMusic, "Аудиофайл (mp3, flac…)") { media.pickAudio() }
            TB(Icons.Outlined.ScreenShare, "Записать звук или экран телефона") { media.capture() }
            TB(Icons.Outlined.AttachFile, "Вложение") { media.attach() }
            TB(Icons.Outlined.ArrowUpward, "Блок вверх") { vm.move(null, -1) }
            TB(Icons.Outlined.ArrowDownward, "Блок вниз") { vm.move(null, 1) }
        }
    }
}

@Composable
private fun TB(icon: ImageVector, desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, desc, tint = MaterialTheme.colorScheme.onSurface.copy(if (enabled) 1f else .3f))
    }
}
