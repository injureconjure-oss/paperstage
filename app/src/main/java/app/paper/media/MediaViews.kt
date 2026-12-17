package app.paper.media

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.paper.editor.EditorViewModel
import app.paper.editor.PlayerBus
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).toInt(); return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}
private fun fmtSize(b: Long) = when {
    b >= 1_048_576 -> String.format(Locale.US, "%.1f МБ", b / 1_048_576.0)
    b >= 1024 -> "${b / 1024} КБ"; else -> "$b Б"
}

/** One attachment block: photo, video, audio recording or file. The block text holds caption / display name. */
@Composable
fun AttachmentBlock(blockId: String, kind: String, attachmentId: String?, text: String, noteId: String, color: Color, vm: EditorViewModel) {
    val ctx = LocalContext.current
    val id = attachmentId ?: return
    val meta = remember(id) { AttachmentStore.readMeta(ctx, noteId, id) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        if (meta == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.BrokenImage, null, tint = color.copy(.6f))
                Text("  Вложение недоступно", color = color.copy(.6f), modifier = Modifier.weight(1f))
                Tools(vm, blockId, color)
            }
            return@Column
        }
        val file = AttachmentStore.file(ctx, meta)
        when (kind) {
            "IMAGE" -> ImagePart(meta, file, ctx, text, color, vm, blockId)
            "VIDEO" -> VideoPart(meta, file, ctx, text, color, vm, blockId)
            "AUDIO" -> AudioPart(meta, file, text, color, vm, blockId)
            else -> FilePart(meta, file, text, color, vm, blockId)
        }
    }
}

@Composable
private fun Tools(vm: EditorViewModel, id: String, color: Color) {
    Row {
        listOf(Icons.Outlined.ArrowUpward to { vm.move(id, -1) }, Icons.Outlined.ArrowDownward to { vm.move(id, 1) }, Icons.Outlined.Delete to { vm.removeBlock(id) })
            .forEach { (ic, f) -> IconButton(onClick = f, Modifier.size(34.dp)) { Icon(ic, null, tint = color.copy(.6f), modifier = Modifier.size(18.dp)) } }
    }
}

@Composable
private fun TextLine(value: String, hint: String, color: Color, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    BasicTextField(value, onChange, textStyle = TextStyle(color = color, fontSize = 14.sp), cursorBrush = SolidColor(color), modifier = modifier,
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, color = color.copy(.4f), fontSize = 14.sp); inner() } })
}

/** Гифка играет сама (Android 9+). На более старых версиях остаётся первый кадр. */
fun isGif(file: File) = Build.VERSION.SDK_INT >= 28 && file.extension.equals("gif", ignoreCase = true)

@Composable
fun GifView(file: File, modifier: Modifier) {
    AndroidView(factory = { c ->
        ImageView(c).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            if (Build.VERSION.SDK_INT >= 28) {
                try {
                    val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { dec, info, _ ->
                        val side = maxOf(info.size.width, info.size.height)
                        dec.setTargetSampleSize(maxOf(1, side / 1080))
                    }
                    setImageDrawable(d)
                    (d as? AnimatedImageDrawable)?.let { it.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE; it.start() }
                } catch (_: Throwable) { }
            }
        }
    }, modifier = modifier)
}

@Composable
private fun ImagePart(m: AttachMeta, file: File, ctx: Context, caption: String, color: Color, vm: EditorViewModel, id: String) {
    val thumb = AttachmentStore.thumbFile(ctx, m)?.takeIf { it.exists() } ?: file
    val bmp by produceState<ImageBitmap?>(null, thumb.path) { value = ImageLoader.load(thumb, 1080) }
    var viewer by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { viewer = true }) {
        val b = bmp
        if (b != null && isGif(file)) GifView(file, Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height))
        else if (b != null) Image(b, caption, Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height), contentScale = ContentScale.FillWidth)
        else Box(Modifier.fillMaxWidth().height(180.dp).background(color.copy(.08f)))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextLine(caption, "Подпись…", color, { vm.setCaption(id, it) }, Modifier.weight(1f).padding(top = 4.dp))
        Tools(vm, id, color)
    }
    if (viewer) ImageViewer(file) { viewer = false }
}

@Composable
fun ImageViewer(file: File, onClose: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, file.path) { value = ImageLoader.load(file, 2560) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (isGif(file)) GifView(file, Modifier.fillMaxSize())
            else bmp?.let {
                Image(it, null, Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }.graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y), contentScale = ContentScale.Fit)
            }
            IconButton(onClick = onClose, Modifier.align(Alignment.TopEnd).statusBarsPadding()) { Icon(Icons.Outlined.Close, "Закрыть", tint = Color.White) }
        }
    }
}

@Composable
fun VideoPlayer(
    file: File, modifier: Modifier, autoPlay: Boolean, onFullscreen: (() -> Unit)?,
    startMs: Long = 0L, onPlayer: ((ExoPlayer) -> Unit)? = null, onRelease: ((ExoPlayer) -> Unit)? = null
) {
    val ctx = LocalContext.current
    val player = remember(file) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            if (startMs > 0L) seekTo(startMs)
            prepare(); playWhenReady = autoPlay
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(player) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        owner.lifecycle.addObserver(o)
        onPlayer?.invoke(player)
        onDispose { owner.lifecycle.removeObserver(o); onRelease?.invoke(player); player.release() }
    }
    AndroidView(factory = { c ->
        PlayerView(c).apply {
            this.player = player
            if (onFullscreen != null) setFullscreenButtonClickListener { onFullscreen() }
        }
    }, modifier = modifier)
}

@Composable
private fun VideoPart(m: AttachMeta, file: File, ctx: Context, caption: String, color: Color, vm: EditorViewModel, id: String) {
    val thumb = AttachmentStore.thumbFile(ctx, m)?.takeIf { it.exists() }
    val bmp by produceState<ImageBitmap?>(null, thumb?.path) { value = thumb?.let { ImageLoader.load(it, 1080) } }
    var playing by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var startAt by remember { mutableLongStateOf(0L) }
    var vp by remember { mutableStateOf<ExoPlayer?>(null) }
    val ratio = bmp?.let { it.width.toFloat() / it.height } ?: (16f / 9f)
    // тап по таймкоду мысли под видео перематывает видео (и запускает его, если оно ещё не играет)
    LaunchedEffect(id) {
        PlayerBus.seek.collect { (bid, ms) ->
            if (bid == id) {
                val p = vp
                if (p != null) { p.seekTo(ms); p.play() } else { startAt = ms; playing = true }
            }
        }
    }
    var markAt by remember { mutableStateOf<Long?>(null) }
    var markText by remember { mutableStateOf("") }
    markAt?.let { at ->
        AlertDialog(
            onDismissRequest = { markAt = null }, title = { Text("Мысль на ${fmtTime(at)}") },
            text = { OutlinedTextField(markText, { markText = it }, placeholder = { Text("Что здесь важно или пришло в голову") }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(enabled = markText.isNotBlank(), onClick = { vm.insertTimeNote(id, at, markText.trim()); markText = ""; markAt = null }) { Text("Добавить") } },
            dismissButton = { TextButton(onClick = { markAt = null }) { Text("Отмена") } }
        )
    }
    Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(Color.Black)) {
        if (playing && !full) VideoPlayer(
            file, Modifier.fillMaxSize(), true,
            onFullscreen = { startAt = vp?.currentPosition ?: startAt; full = true; playing = false },
            startMs = startAt, onPlayer = { vp = it }, onRelease = { p -> if (vp === p) vp = null }
        )
        else {
            bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color(0x99000000)).clickable { startAt = 0L; playing = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.PlayArrow, "Воспроизвести", tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Text(fmtTime(m.durationMs), color = Color.White, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextLine(caption, "Подпись…", color, { vm.setCaption(id, it) }, Modifier.weight(1f).padding(top = 4.dp))
        IconButton(onClick = { markAt = vp?.currentPosition ?: startAt }, Modifier.size(34.dp)) {
            Icon(Icons.Outlined.AddComment, "Мысль на этом месте", tint = color.copy(.8f), modifier = Modifier.size(20.dp))
        }
        Tools(vm, id, color)
    }
    if (full) Dialog(onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VideoPlayer(
                file, Modifier.fillMaxSize(), true, null,
                startMs = startAt, onPlayer = { vp = it }, onRelease = { p -> if (vp === p) vp = null }
            )
            IconButton(onClick = { full = false }, Modifier.align(Alignment.TopEnd).statusBarsPadding()) { Icon(Icons.Outlined.Close, "Закрыть", tint = Color.White) }
        }
    }
}

/** Форма звука: тап и перетаскивание перематывают, выбранный отрезок A–B подсвечен. */
@Composable
private fun WaveSeek(peaks: FloatArray, progress: Float, a: Float?, b: Float?, color: Color, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        modifier.height(52.dp)
            .pointerInput(Unit) { detectTapGestures { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> onSeek((change.position.x / size.width).coerceIn(0f, 1f)) } }
    ) {
        val n = peaks.size
        val w = size.width / n
        if (a != null) {
            val end = b ?: a
            drawRect(accent.copy(alpha = .18f), Offset(a * size.width, 0f), Size(((end - a) * size.width).coerceAtLeast(2f), size.height))
        }
        peaks.forEachIndexed { i, p ->
            val x = i * w + w / 2
            val h = maxOf(p, 0.05f) * size.height
            val c = if (i.toFloat() / n <= progress) accent else color.copy(alpha = .35f)
            drawLine(c, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), strokeWidth = w * 0.6f, cap = StrokeCap.Round)
        }
        if (a != null) drawLine(accent, Offset(a * size.width, 0f), Offset(a * size.width, size.height), strokeWidth = 3f)
        if (b != null) drawLine(accent, Offset(b * size.width, 0f), Offset(b * size.width, size.height), strokeWidth = 3f)
    }
}

@Composable
private fun AudioPart(m: AttachMeta, file: File, name: String, color: Color, vm: EditorViewModel, id: String) {
    val ctx = LocalContext.current
    val player = remember(file) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); prepare() } }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loopA by remember { mutableStateOf<Long?>(null) }
    var loopB by remember { mutableStateOf<Long?>(null) }
    val dur = if (m.durationMs > 0) m.durationMs else 1L
    val wave by produceState<FloatArray?>(null, file.path) { value = Waveform.load(file, m.durationMs) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) { player.seekTo(0); player.pause(); pos = 0 } }
        }
        player.addListener(l); onDispose { player.removeListener(l); player.release() }
    }
    LaunchedEffect(playing, loopA, loopB) {
        while (playing) {
            val p = player.currentPosition
            val a = loopA; val b = loopB
            if (a != null && b != null && p >= b) { player.seekTo(a); pos = a } else pos = p
            delay(if (b != null) 30 else 200)
        }
        pos = player.currentPosition
    }
    LaunchedEffect(id) { PlayerBus.seek.collect { (bid, ms) -> if (bid == id) { player.seekTo(ms); pos = ms; player.play() } } }
    var markAt by remember { mutableStateOf<Long?>(null) }
    var markText by remember { mutableStateOf("") }
    markAt?.let { at ->
        AlertDialog(
            onDismissRequest = { markAt = null }, title = { Text("Мысль на ${fmtTime(at)}") },
            text = { OutlinedTextField(markText, { markText = it }, placeholder = { Text("Что здесь важно или пришло в голову") }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(enabled = markText.isNotBlank(), onClick = { vm.insertTimeNote(id, at, markText.trim()); markText = ""; markAt = null }) { Text("Добавить") } },
            dismissButton = { TextButton(onClick = { markAt = null }) { Text("Отмена") } }
        )
    }
    val loopLabel = when {
        loopA == null -> "A–B"
        loopB == null -> "A ${fmtTime(loopA!!)} → B?"
        else -> "${fmtTime(loopA!!)}–${fmtTime(loopB!!)} ✕"
    }
    val jobs by Transcriber.states.collectAsState()
    val job = jobs[m.id]
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color.copy(.08f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GraphicEq, null, tint = color.copy(.7f))
            TextLine(name, "Название записи", color, { vm.setCaption(id, it) }, Modifier.weight(1f).padding(horizontal = 8.dp))
            Tools(vm, id, color)
        }
        val peaks = wave
        if (peaks != null) {
            WaveSeek(
                peaks, (pos.toFloat() / dur).coerceIn(0f, 1f),
                loopA?.let { it.toFloat() / dur }, loopB?.let { it.toFloat() / dur }, color,
                onSeek = { f -> pos = (f * dur).toLong(); player.seekTo(pos) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            )
        } else {
            Slider(value = (pos.toFloat() / dur).coerceIn(0f, 1f), onValueChange = { pos = (it * dur).toLong(); player.seekTo(pos) }, modifier = Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (playing) player.pause() else player.play() }) {
                Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playing) "Пауза" else "Играть", tint = color, modifier = Modifier.size(32.dp))
            }
            Text("${fmtTime(pos)} / ${fmtTime(m.durationMs)}", color = color.copy(.7f), fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                val cur = player.currentPosition
                val a = loopA; val b = loopB
                when {
                    a == null -> loopA = cur
                    b == null -> if (cur > a + 300) loopB = cur else Toast.makeText(ctx, "Точка B должна быть правее точки A", Toast.LENGTH_SHORT).show()
                    else -> { loopA = null; loopB = null }
                }
            }) { Text(loopLabel, color = color, fontSize = 12.sp) }
            IconButton(onClick = { markAt = player.currentPosition }) { Icon(Icons.Outlined.AddComment, "Мысль на этом месте", tint = color) }
            TextButton(onClick = {
                speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; 2f -> 0.75f; else -> 1f }
                player.setPlaybackSpeed(speed)
            }) { Text(if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x", color = color) }
        }
        // расшифровка: текст появится обычными абзацами под записью, сама запись остаётся
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (job == null || job is Transcriber.State.Failed) {
                TextButton(onClick = { Transcriber.start(ctx, m) }) {
                    Icon(Icons.Outlined.Subtitles, null, tint = color, modifier = Modifier.size(18.dp))
                    Text("  В текст", color = color, fontSize = 12.sp)
                }
                if (job is Transcriber.State.Failed) Text(job.message, color = color.copy(.7f), fontSize = 12.sp, modifier = Modifier.weight(1f))
            } else {
                CircularProgressIndicator(Modifier.padding(start = 12.dp).size(16.dp), color = color, strokeWidth = 2.dp)
                val label = if (job is Transcriber.State.Working) "Расшифровываю… ${job.percent}%" else "В очереди на расшифровку…"
                Text(label, color = color.copy(.7f), fontSize = 12.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                TextButton(onClick = { Transcriber.cancel(m.id) }) { Text("Отмена", color = color, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun FilePart(m: AttachMeta, file: File, name: String, color: Color, vm: EditorViewModel, id: String) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color.copy(.08f))
        .clickable {
            try {
                val uri = FileProvider.getUriForFile(ctx, "app.paper.files", file)
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, m.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: Exception) { Toast.makeText(ctx, "Нет приложения для открытия этого файла", Toast.LENGTH_SHORT).show() }
        }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.InsertDriveFile, null, tint = color.copy(.8f), modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            TextLine(name, "Имя файла", color, { vm.setCaption(id, it) })
            Text("${m.file.substringAfterLast('.').uppercase()} · ${fmtSize(m.size)}", color = color.copy(.6f), fontSize = 12.sp)
        }
        Tools(vm, id, color)
    }
}

// ---------------- Dictaphone ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecorderSheet(noteId: String, autoStart: Boolean = false, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val st by RecorderState.state.collectAsState()
    val amps by RecorderState.amps.collectAsState()
    var denied by remember { mutableStateOf(false) }
    val error by RecorderState.error.collectAsState()
    var wasActive by remember { mutableStateOf(st.status != RecorderState.Status.IDLE) }
    LaunchedEffect(st.status) {
        if (st.status != RecorderState.Status.IDLE) wasActive = true else if (wasActive) onDismiss()
    }
    fun send(action: String) {
        val i = Intent(ctx, RecorderService::class.java).setAction(action).putExtra("noteId", noteId)
        try {
            if (action == RecorderService.START) { RecorderState.error.value = null; ContextCompat.startForegroundService(ctx, i) } else ctx.startService(i)
        } catch (e: Exception) { RecorderState.error.value = e.message ?: e.javaClass.simpleName }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.RECORD_AUDIO] == true) { denied = false; send(RecorderService.START) } else denied = true
    }
    fun start() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) send(RecorderService.START)
        else launcher.launch(buildList { add(Manifest.permission.RECORD_AUDIO); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }.toTypedArray())
    }
    LaunchedEffect(Unit) { if (autoStart && RecorderState.state.value.status == RecorderState.Status.IDLE) start() }
    val other = st.status != RecorderState.Status.IDLE && st.noteId != noteId
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Диктофон", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Text(fmtTime(st.elapsedMs), style = MaterialTheme.typography.headlineLarge)
            val bar = MaterialTheme.colorScheme.primary
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(72.dp).padding(vertical = 8.dp)) {
                val n = 60; val gap = size.width / n
                amps.forEachIndexed { i, a ->
                    val h = a.coerceAtLeast(0.04f) * size.height
                    val x = size.width - (amps.size - i) * gap + gap / 2
                    drawLine(bar, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), strokeWidth = gap * 0.5f, cap = StrokeCap.Round)
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                other -> Text("Запись идёт в другой заметке. Остановите её там.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                st.status == RecorderState.Status.IDLE -> {
                    Text("Для записи нужен доступ к микрофону. Запись продолжится в фоне, если вы свернёте приложение, пока вы не нажмёте «Стоп».",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    error?.let { Text("Не удалось начать запись: $it", color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                    if (denied) {
                        Spacer(Modifier.height(8.dp))
                        Text("Доступ к микрофону запрещён.", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }) { Text("Открыть настройки") }
                    }
                    Spacer(Modifier.height(16.dp))
                    FilledIconButton(onClick = { start() }, Modifier.size(72.dp)) { Icon(Icons.Outlined.Mic, "Начать запись", modifier = Modifier.size(32.dp)) }
                }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (st.status == RecorderState.Status.RECORDING)
                        FilledTonalIconButton(onClick = { send(RecorderService.PAUSE) }, Modifier.size(64.dp)) { Icon(Icons.Outlined.Pause, "Пауза", modifier = Modifier.size(30.dp)) }
                    else
                        FilledTonalIconButton(onClick = { send(RecorderService.RESUME) }, Modifier.size(64.dp)) { Icon(Icons.Outlined.Mic, "Продолжить", modifier = Modifier.size(30.dp)) }
                    FilledIconButton(onClick = { send(RecorderService.STOP) }, Modifier.size(72.dp)) { Icon(Icons.Outlined.Stop, "Стоп и сохранить", modifier = Modifier.size(34.dp)) }
                }
            }
        }
    }
}
