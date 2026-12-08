package app.paper.ui.media

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.paper.PaperApp
import app.paper.database.AttachmentEntity
import app.paper.media.ImageLoader
import app.paper.media.fmtTime
import java.io.File

private val filters = listOf("ALL" to "Все", "IMAGE" to "Фото", "VIDEO" to "Видео", "AUDIO" to "Аудио", "DRAWING" to "Рисунки", "FILE" to "Файлы")

/** All attachments from every note; tapping a tile opens the note that contains it. */
@Composable
fun MediaGalleryScreen(onOpen: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val all by app.db.attachments().observeAll().collectAsState(emptyList())
    var filter by remember { mutableStateOf("ALL") }
    val list = all.filter { filter == "ALL" || it.kind == filter }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Медиа", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filters) { (k, t) -> FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(t) }) }
        }
        Spacer(Modifier.height(12.dp))
        if (list.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Здесь появятся фото, видео и записи из ваших заметок", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.id }) { Tile(it, onOpen) }
        }
    }
}

@Composable
private fun Tile(a: AttachmentEntity, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val visual = a.kind == "IMAGE" || a.kind == "VIDEO" || a.kind == "DRAWING"
    val f = File(ctx.filesDir, a.thumbPath ?: a.relativePath)
    val bmp by produceState<ImageBitmap?>(null, f.path) { value = if (visual) ImageLoader.load(f, 360) else null }
    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onOpen(a.noteId) }) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (!visual || bmp == null) Column(Modifier.align(Alignment.Center).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (a.kind == "AUDIO") Icons.Outlined.GraphicEq else Icons.Outlined.InsertDriveFile, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(a.displayName, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (a.kind == "VIDEO") Icon(Icons.Outlined.PlayCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(32.dp))
        if ((a.kind == "VIDEO" || a.kind == "AUDIO") && (a.durationMs ?: 0) > 0)
            Text(fmtTime(a.durationMs!!), color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp))
    }
}
