package app.paper.media

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.paper.PaperApp
import app.paper.editor.BT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Плееры только для воспроизведения: показывают аудио и видео из заметки, привязанной к мысли.
 * Не зависят от редактора, поэтому работают на карточке мысли в разделе «Мысли».
 */
@Composable
fun ThoughtMediaClips(noteId: String, color: Color) {
    val ctx = LocalContext.current
    // Следим за блоками заметки: клип, записанный уже после появления стикера, сразу появляется в «Мыслях».
    val clips by remember(noteId) {
        val app = ctx.applicationContext as PaperApp
        app.db.blocks().observeFor(noteId).map { blocks ->
            runCatching {
                blocks
                    .filter { (it.type == BT.AUDIO || it.type == BT.VIDEO) && it.attachmentId != null }
                    .mapNotNull { b -> metaOf(app, ctx, noteId, b.attachmentId!!)?.let { it to b.type } }
                    .filter { AttachmentStore.file(ctx, it.first).exists() }
            }.getOrDefault(emptyList())
        }.flowOn(Dispatchers.IO)
    }.collectAsState(emptyList())
    if (clips.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        clips.forEach { (m, type) ->
            val file = AttachmentStore.file(ctx, m)
            key(m.id) {
                if (type == BT.VIDEO) {
                    VideoPlayer(file, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)), autoPlay = false, onFullscreen = null)
                } else {
                    ThoughtAudio(m, file, color)
                }
            }
        }
    }
}

/** Описание вложения: сначала файл .meta рядом с клипом, а если его нет (старые заметки), запись из базы. */
private suspend fun metaOf(app: PaperApp, ctx: android.content.Context, noteId: String, attId: String): AttachMeta? {
    AttachmentStore.readMeta(ctx, noteId, attId)?.let { return it }
    val a = app.db.attachments().get(attId) ?: return null
    val fileName = a.relativePath.substringAfterLast('/')
    return AttachMeta(a.id, noteId, a.kind, a.displayName, a.mime, fileName, a.thumbPath?.substringAfterLast('/'), a.sizeBytes, a.durationMs ?: 0L)
}

@Composable
private fun ThoughtAudio(m: AttachMeta, file: File, color: Color) {
    val ctx = LocalContext.current
    val player = remember(file) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); prepare() } }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    val dur = if (m.durationMs > 0) m.durationMs else 1L
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) { player.seekTo(0); player.pause(); pos = 0 } }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    LaunchedEffect(playing) {
        while (playing) { pos = player.currentPosition; delay(200) }
        pos = player.currentPosition
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x22000000)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { if (playing) player.pause() else player.play() }) {
            Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playing) "Пауза" else "Играть", tint = color)
        }
        Slider(
            value = (pos.toFloat() / dur).coerceIn(0f, 1f),
            onValueChange = { pos = (it * dur).toLong(); player.seekTo(pos) },
            modifier = Modifier.weight(1f)
        )
        Text("${fmtTime(pos)} / ${fmtTime(m.durationMs)}", color = color.copy(.75f), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp))
    }
}
