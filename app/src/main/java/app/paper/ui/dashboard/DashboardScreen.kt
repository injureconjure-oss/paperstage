package app.paper.ui.dashboard

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.backgrounds.Contrast
import app.paper.core.theme.LocalCardRadius
import app.paper.database.NoteEntity
import app.paper.ui.common.BgImage
import app.paper.ui.common.PanelSurface
import app.paper.ui.common.rememberBg
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Full-screen feed of the user's own notes: quick actions, pinned, open tasks and recent notes. */
@Composable
fun DashboardScreen(onOpen: (String) -> Unit, onAction: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    val notes by app.db.notes().observe("").collectAsState(emptyList())
    val tasks by app.db.blocks().observeTasks(8).collectAsState(emptyList())
    val pinned = notes.filter { it.pinned }
    val recent = notes.filter { !it.pinned }.sortedByDescending { it.updatedAt }.take(20)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(DateFormat.getDateInstance(DateFormat.FULL).format(Date()), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Quick(Icons.Outlined.Edit, "Заметка", Modifier.weight(1f)) { onAction("NEW") }
                Quick(Icons.Outlined.Mic, "Аудио", Modifier.weight(1f)) { onAction("AUDIO") }
                Quick(Icons.Outlined.PhotoCamera, "Фото", Modifier.weight(1f)) { onAction("PHOTO") }
                Quick(Icons.Outlined.CheckBox, "Чек-лист", Modifier.weight(1f)) { onAction("CHECKLIST") }
            }
        }
        if (pinned.isNotEmpty()) {
            item { Section("Закреплённые") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(pinned, key = { it.id }) { FeedCard(it, Modifier.width(220.dp), onOpen) }
                }
            }
        }
        if (tasks.isNotEmpty()) {
            item { Section("Задачи") }
            items(tasks, key = { it.id }) { t ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(t.noteId) }.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scope.launch { app.notes.toggleTask(t.id) } }) {
                        Icon(if (t.checked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, "Отметить", tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(t.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (t.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            textDecoration = if (t.checked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                        Text(t.title.ifBlank { "Без названия" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Section("Последние") }
        if (recent.isEmpty() && pinned.isEmpty()) item { Text("Пока нет заметок. Нажмите «Заметка», чтобы начать.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(recent, key = { it.id }) { FeedCard(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp), onOpen) }
    }
}

@Composable
private fun Section(t: String) = Text(t, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))

@Composable
private fun Quick(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    PanelSurface(modifier, RoundedCornerShape(LocalCardRadius.current.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun FeedCard(n: NoteEntity, modifier: Modifier, onOpen: (String) -> Unit) {
    val r = LocalCardRadius.current.dp
    val bg = rememberBg(n.id, n.backgroundId)
    val text = if (bg != null) Contrast.ensure(bg.defaultText, if (bg.isDark) Color(0xFF222222) else Color(0xFFEEEEEE)) else MaterialTheme.colorScheme.onSurface
    Box(modifier.clip(RoundedCornerShape(r)).background(MaterialTheme.colorScheme.surfaceVariant)
        .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(r)).clickable { onOpen(n.id) }) {
        if (bg != null) BgImage(bg, Modifier.matchParentSize())
        Column(Modifier.padding(14.dp)) {
            Text(n.title.ifBlank { "Без названия" }, style = MaterialTheme.typography.titleMedium, color = text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (n.preview.isNotBlank()) Text(n.preview, style = MaterialTheme.typography.bodyMedium, color = text.copy(.8f), maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(n.updatedAt)), style = MaterialTheme.typography.labelSmall, color = text.copy(.6f))
        }
    }
}
