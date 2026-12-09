package app.paper.editor

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.paper.PaperApp
import app.paper.export.Doc
import app.paper.export.Exporter
import app.paper.security.LocalRequireUnlock
import app.paper.security.PinSetupDialog
import app.paper.security.SecurityStore
import app.paper.ui.home.flattenFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

private val labels = listOf(0xFFC0392B, 0xFFD9822B, 0xFFE8C547, 0xFF3E7C59, 0xFF2F5C8F, 0xFF6B4C9A)
private val exports = listOf("TXT" to "text/plain", "MD" to "text/markdown", "HTML" to "text/html", "PDF" to "application/pdf", "JSON" to "application/json", "ZIP" to "application/zip")
private val repeats = listOf("NONE" to "Один раз", "DAILY" to "Каждый день", "WEEKLY" to "Каждую неделю", "MONTHLY" to "Каждый месяц")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteOptionsSheet(vm: EditorViewModel, onDismiss: () -> Unit, onHistory: () -> Unit, onTrashed: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    val repo = app.notes; val id = vm.noteId
    val requireUnlock = LocalRequireUnlock.current
    val note by app.db.notes().observeOne(id).collectAsState(null)
    val folders by app.db.org().observeFolders().collectAsState(emptyList())
    val tags by app.db.org().observeTags().collectAsState(emptyList())
    val noteTags by app.db.org().observeNoteTagIds(id).collectAsState(emptyList())
    val reminders by app.db.org().observeReminders(id).collectAsState(emptyList())
    var newTag by remember { mutableStateOf("") }
    var pinDialog by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf("NONE") }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var pickedDate by remember { mutableStateOf<Long?>(null) }
    var exportKind by remember { mutableStateOf<String?>(null) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { showDate = true }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val kind = exportKind
        if (uri != null && kind != null) {
            val (n, b) = vm.docForExport()
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { Exporter.write(ctx, Doc(n, b), kind, it) } }.isSuccess }
                Toast.makeText(ctx, if (ok) "Экспортировано" else "Не удалось экспортировать", Toast.LENGTH_SHORT).show()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        val n = note
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text("Параметры заметки", style = MaterialTheme.typography.titleMedium) }
            item {
                Toggle("Избранное", n?.favorite == true) { v -> scope.launch { repo.setFavorite(id, v) } }
                Toggle("Закрепить", n?.pinned == true) { v -> scope.launch { repo.setPinned(id, v) } }
                Toggle("Скрытая (видна, только если включён показ скрытых)", n?.hidden == true) { v -> scope.launch { vm.flush(); repo.setNoteHidden(id, v) } }
                Toggle("Защитить PIN / отпечатком", n?.locked == true) { v ->
                    if (v) { if (SecurityStore.hasPin(ctx)) scope.launch { vm.flush(); repo.setLocked(id, true) } else pinDialog = true }
                    else requireUnlock { scope.launch { repo.setLocked(id, false) } }
                }
            }
            item {
                Text("Цветная метка", style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    item { FilterChip(selected = n?.labelColor == null, onClick = { scope.launch { repo.setLabel(id, null) } }, label = { Text("Нет") }) }
                    items(labels) { c ->
                        val sel = n?.labelColor == c
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                            .border(if (sel) 3.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable { scope.launch { repo.setLabel(id, c) } })
                    }
                }
            }
            item {
                Text("Папка", style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = n?.folderId == null, onClick = { scope.launch { repo.setFolder(id, null) } }, label = { Text("Без папки") }) }
                    items(flattenFolders(folders), key = { it.first.id }) { (f, d) ->
                        FilterChip(selected = n?.folderId == f.id, onClick = { scope.launch { repo.setFolder(id, f.id) } }, label = { Text("  ".repeat(d) + f.name) })
                    }
                }
            }
            item {
                Text("Теги", style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tags, key = { it.id }) { t ->
                        val on = t.id in noteTags
                        FilterChip(selected = on, onClick = { scope.launch { repo.toggleTag(id, t.id, !on) } }, label = { Text("#" + t.name) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newTag, { newTag = it }, singleLine = true, placeholder = { Text("Новый тег") }, modifier = Modifier.weight(1f))
                    TextButton(enabled = newTag.isNotBlank(), onClick = { val t = newTag; newTag = ""; scope.launch { repo.addTag(id, t) } }) { Text("Добавить") }
                }
            }
            item {
                Text("Напоминание", style = MaterialTheme.typography.labelSmall)
                reminders.firstOrNull()?.let { r ->
                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.fireAt)) + " · " + (repeats.first { it.first == r.repeatMode }.second))
                    TextButton(onClick = { scope.launch { repo.clearReminders(id) } }) { Text("Убрать напоминание") }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(repeats) { (k, t) -> FilterChip(selected = repeat == k, onClick = { repeat = k }, label = { Text(t) }) }
                }
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else showDate = true
                }) { Text(if (reminders.isEmpty()) "Задать дату и время" else "Изменить") }
                if (Build.VERSION.SDK_INT >= 31 && !ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms())
                    TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }) { Text("Разрешить точные напоминания") }
            }
            item {
                TextButton(onClick = onHistory) { Text("История изменений") }
                Text("Экспорт", style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(exports) { (k, mime) ->
                        AssistChip(onClick = {
                            exportKind = k
                            val base = (vm.state.value.title.ifBlank { "note" }).replace(Regex("[^\\p{L}\\p{N}_ -]"), "_").take(40)
                            exportLauncher.launch("$base.${if (k == "ZIP") "zip" else Exporter.ext(k)}")
                        }, label = { Text(if (k == "ZIP") "ZIP с вложениями" else k) })
                    }
                }
            }
            item {
                OutlinedButton(onClick = { scope.launch { vm.flush(); repo.setArchived(id, true); onTrashed() } }) { Text("В архив") }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = { scope.launch { vm.flush(); repo.trash(id); onTrashed() } }) { Text("В корзину", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (pinDialog) PinSetupDialog(onDone = { pinDialog = false; scope.launch { vm.flush(); repo.setLocked(id, true) } }, onCancel = { pinDialog = false })
    if (showDate) {
        val ds = rememberDatePickerState(initialSelectedDateMillis = System.currentTimeMillis())
        DatePickerDialog(onDismissRequest = { showDate = false },
            confirmButton = { TextButton(onClick = { pickedDate = ds.selectedDateMillis; showDate = false; showTime = pickedDate != null }) { Text("Далее") } },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Отмена") } }) { DatePicker(state = ds) }
    }
    if (showTime) {
        val ts = rememberTimePickerState(initialHour = 9, initialMinute = 0, is24Hour = true)
        AlertDialog(onDismissRequest = { showTime = false }, title = { Text("Время") }, text = { TimePicker(state = ts) },
            confirmButton = {
                TextButton(onClick = {
                    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = pickedDate ?: 0L }
                    val at = Calendar.getInstance().apply { clear(); set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), ts.hour, ts.minute) }.timeInMillis
                    showTime = false
                    if (at <= System.currentTimeMillis()) Toast.makeText(ctx, "Это время уже прошло", Toast.LENGTH_SHORT).show()
                    else scope.launch { repo.setReminder(id, at, repeat) }
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Отмена") } })
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(checked, onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionsSheet(vm: EditorViewModel, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val versions by app.db.org().observeVersions(vm.noteId).collectAsState(emptyList())
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("История изменений", style = MaterialTheme.typography.titleMedium) }
            if (versions.isEmpty()) item { Text("Версии появятся после первых правок.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(versions, key = { it.id }) { v ->
                ListItem(
                    headlineContent = { Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(v.createdAt))) },
                    supportingContent = { Text(v.title.ifBlank { Snapshot.preview(v.data) }.ifBlank { "(пусто)" }, maxLines = 1) },
                    trailingContent = { TextButton(onClick = { vm.restoreVersion(v.title, Snapshot.decode(v.data)); onDismiss() }) { Text("Вернуть") } })
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
