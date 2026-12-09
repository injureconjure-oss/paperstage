package app.paper.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.paper.backgrounds.PaperBackgrounds
import app.paper.PaperApp
import app.paper.score.ScoreBackgrounds
import app.paper.score.ScoreSettings
import app.paper.media.AttachmentStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val textColors = listOf(0xFF1A1A1A, 0xFF3B2F2A, 0xFF7A1F2B, 0xFF1B2A49, 0xFF2F5C8F, 0xFF3E7C59, 0xFF6B4A2F, 0xFFF5F1E8, 0xFFFFFFFF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleSheet(vm: EditorViewModel, st: EditorState, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ns = st.style
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) { AttachmentStore.importBackground(ctx, vm.noteId, uri) }
            if (name != null) vm.setCustomBackground(name)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text("Оформление заметки", style = MaterialTheme.typography.titleMedium) }
            item {
                Text("Шрифт", style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NOTE_FONTS) { (k, t) -> FilterChip(selected = ns.font == k, onClick = { vm.setStyle { it.copy(font = k) } }, label = { Text(t) }) }
                }
            }
            item {
                Text("Размер текста: ${ns.size.toInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(value = ns.size, onValueChange = { vm.setStyle { s -> s.copy(size = it) } }, valueRange = 14f..28f)
            }
            item {
                Text("Межстрочный интервал: ${"%.1f".format(ns.spacing)}", style = MaterialTheme.typography.labelSmall)
                Slider(value = ns.spacing, onValueChange = { vm.setStyle { s -> s.copy(spacing = it) } }, valueRange = 1.1f..2.2f)
            }
            item {
                Text("Выравнивание", style = MaterialTheme.typography.labelSmall)
                Row {
                    listOf("start" to Icons.Outlined.FormatAlignLeft, "center" to Icons.Outlined.FormatAlignCenter,
                        "end" to Icons.Outlined.FormatAlignRight, "justify" to Icons.Outlined.FormatAlignJustify).forEach { (k, ic) ->
                        IconButton(onClick = { vm.setStyle { it.copy(align = k) } }) {
                            Icon(ic, k, tint = if (ns.align == k) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                Text("Цвет текста (если плохо читается на фоне, подстроится автоматически)", style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    item { FilterChip(selected = ns.color == null, onClick = { vm.setStyle { it.copy(color = null) } }, label = { Text("Авто") }) }
                    items(textColors) { c ->
                        val sel = ns.color == c
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                            .border(if (sel) 3.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable { vm.setStyle { it.copy(color = c) } })
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Декоративный фон", Modifier.weight(1f))
                    Switch(checked = ns.decor, onCheckedChange = { v -> vm.setStyle { it.copy(decor = v) } })
                }
            }
            if (ns.decor) {
                item {
                    Text("Затемнение фона: ${(ns.dim * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(value = ns.dim, onValueChange = { v -> vm.setStyle { s -> s.copy(dim = v) } }, valueRange = 0f..0.9f)
                }
                item {
                    Text("Стекло под текстом: ${(ns.panel * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(value = ns.panel, onValueChange = { v -> vm.setStyle { s -> s.copy(panel = v) } }, valueRange = 0f..0.9f)
                    Text("Если на фоне-фото текст плохо читается: поднимите затемнение или добавьте стекло.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Text("Фон", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.setBackground(null) }) { Text("Стандартный") }
                    Button(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Outlined.AddPhotoAlternate, null); Spacer(Modifier.width(6.dp)); Text("Своё фото")
                    }
                }
            }
            PaperBackgrounds.byCollection().forEach { (col, list) ->
                item { Text("${col.title} Collection", style = MaterialTheme.typography.titleMedium) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(list, key = { it.id }) { b ->
                            val sel = st.backgroundId == b.id
                            Image(painterResource(b.res), b.name, Modifier.width(80.dp).height(110.dp).clip(RoundedCornerShape(12.dp))
                                .border(if (sel) 2.dp else 0.5.dp, MaterialTheme.colorScheme.primary.copy(if (sel) 1f else .3f), RoundedCornerShape(12.dp))
                                .clickable { vm.setBackground(b.id) }, contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
            item { Text("Фоны партитуры", style = MaterialTheme.typography.titleMedium) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OutlinedButton(onClick = { vm.setBackground(ScoreSettings.bgId(ctx.applicationContext as PaperApp)) }, modifier = Modifier.height(110.dp)) { Text("Мой по\nумолчанию") }
                    }
                    items(ScoreBackgrounds.all, key = { it.id }) { b ->
                        val sel = st.backgroundId == b.id
                        Image(painterResource(b.res), b.name, Modifier.width(80.dp).height(110.dp).clip(RoundedCornerShape(12.dp))
                            .border(if (sel) 2.dp else 0.5.dp, MaterialTheme.colorScheme.primary.copy(if (sel) 1f else .3f), RoundedCornerShape(12.dp))
                            .clickable { vm.setBackground(b.id) }, contentScale = ContentScale.Crop)
                    }
                }
            }
            item {
                TextButton(onClick = { vm.resetStyle() }) { Icon(Icons.Outlined.RestartAlt, null); Spacer(Modifier.width(6.dp)); Text("Вернуть стандартное оформление") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
