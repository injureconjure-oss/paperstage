package app.paper.ui.more

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.core.theme.ThemeSettings
import app.paper.export.Backup
import app.paper.export.Importer
import app.paper.security.LocalRequireUnlock
import app.paper.security.PinSetupDialog
import app.paper.security.SecurityStore
import app.paper.ui.appearance.AppearanceScreen
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun MoreScreen(settings: ThemeSettings, onSettings: (ThemeSettings) -> Unit, onOpen: (String) -> Unit) {
    var sub by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = sub.isNotEmpty()) { sub = "" }
    if (sub.isEmpty()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text("Ещё", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(20.dp))
            val app = LocalContext.current.applicationContext as PaperApp
            val thoughtsOn by app.thoughtsOn.collectAsState()
            ListItem(colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent), headlineContent = { Text("Раздел «Мысли»") },
                supportingContent = { Text("Стикеры к песне, фильму или книге с таймкодом") },
                leadingContent = { Icon(Icons.Outlined.Lightbulb, null) },
                trailingContent = { Switch(checked = thoughtsOn, onCheckedChange = { app.setThoughtsOn(it) }) })
            val showHidden by app.db.org().observeShowHidden().collectAsState(null)
            val hiddenScope = rememberCoroutineScope()
            ListItem(colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent), headlineContent = { Text("Показывать скрытые") },
                supportingContent = { Text("Скрытые заметки и папки видны, только пока включено") },
                leadingContent = { Icon(Icons.Outlined.VisibilityOff, null) },
                trailingContent = { Switch(checked = showHidden == 1, onCheckedChange = { v -> hiddenScope.launch { app.notes.setShowHidden(v) } }) })
            listOf(Triple("theme", "Оформление", Icons.Outlined.Palette), Triple("reminders", "Напоминания", Icons.Outlined.Notifications),
                Triple("archive", "Архив", Icons.Outlined.Archive), Triple("trash", "Корзина", Icons.Outlined.Delete),
                Triple("stickers", "Стикеры", Icons.Outlined.EmojiEmotions), Triple("scorebg", "Фон партитуры", Icons.Outlined.LibraryMusic), Triple("security", "Безопасность", Icons.Outlined.Lock), Triple("links", "Ссылки по магазинам", Icons.Outlined.Storefront), Triple("bookmarks", "Закладки браузера", Icons.Outlined.Bookmarks), Triple("backup", "Копии и импорт", Icons.Outlined.Backup)).forEach { (k, t, ic) ->
                ListItem(colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent), headlineContent = { Text(t) }, leadingContent = { Icon(ic, null) }, modifier = Modifier.clickable { sub = k })
            }
        }
    } else Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = { sub = "" }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад") }
            Text(when (sub) { "theme" -> "Оформление"; "reminders" -> "Напоминания"; "archive" -> "Архив"; "trash" -> "Корзина"; "security" -> "Безопасность"; "links" -> "Ссылки по магазинам"; "bookmarks" -> "Закладки браузера"; "scorebg" -> "Фон партитуры"; "stickers" -> "Стикеры"; else -> "Копии и импорт" }, style = MaterialTheme.typography.titleMedium)
        }
        when (sub) {
            "theme" -> AppearanceScreen(settings, onSettings, embedded = true)
            "reminders" -> RemindersPage(onOpen)
            "archive" -> TrashPage(archive = true, onOpen)
            "trash" -> TrashPage(archive = false, onOpen)
            "security" -> SecurityPage()
            "links" -> app.paper.ui.links.LinksPage(onOpen)
            "bookmarks" -> app.paper.ui.links.BookmarksPage()
            "scorebg" -> app.paper.ui.score.ScoreSettingsPage()
            "stickers" -> app.paper.stickers.StickerLibraryPage()
            else -> BackupPage(onOpen)
        }
    }
}

@Composable
private fun RemindersPage(onOpen: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    val reminders by app.db.org().observeAllReminders().collectAsState(emptyList())
    val notes by app.db.notes().observeCalendar().collectAsState(emptyList())
    if (reminders.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Нет запланированных напоминаний", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    LazyColumn {
        items(reminders, key = { it.id }) { r ->
            val n = notes.firstOrNull { it.id == r.noteId }
            ListItem(colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent), headlineContent = { Text(n?.title?.ifBlank { "Без названия" } ?: "Заметка") },
                supportingContent = { Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.fireAt)) + when (r.repeatMode) { "DAILY" -> " · каждый день"; "WEEKLY" -> " · каждую неделю"; "MONTHLY" -> " · каждый месяц"; else -> "" }) },
                trailingContent = { IconButton(onClick = { scope.launch { app.notes.clearReminders(r.noteId) } }) { Icon(Icons.Outlined.Close, "Отменить") } },
                modifier = Modifier.clickable { onOpen(r.noteId) })
        }
    }
}

@Composable
private fun TrashPage(archive: Boolean, onOpen: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    val notes by (if (archive) app.db.notes().observeArchived() else app.db.notes().observeTrashed()).collectAsState(emptyList())
    var confirm by remember { mutableStateOf<String?>(null) }
    Column {
        if (!archive) Text("Заметки хранятся в корзине 30 дней, затем удаляются навсегда.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (notes.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (archive) "Архив пуст" else "Корзина пуста", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        LazyColumn {
            items(notes, key = { it.id }) { n ->
                ListItem(colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent), headlineContent = { Text(n.title.ifBlank { "Без названия" }, maxLines = 1) },
                    supportingContent = { Text(if (n.locked) "Заметка защищена" else n.preview.replace('\n', ' '), maxLines = 1) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { scope.launch { app.notes.restore(n.id) } }) { Icon(Icons.Outlined.Restore, "Восстановить") }
                            if (!archive) IconButton(onClick = { confirm = n.id }) { Icon(Icons.Outlined.DeleteForever, "Удалить навсегда") }
                        }
                    }, modifier = Modifier.clickable { if (archive) onOpen(n.id) })
            }
        }
    }
    confirm?.let { id ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Удалить навсегда?") }, text = { Text("Заметку и все её вложения нельзя будет вернуть.") },
            confirmButton = { TextButton(onClick = { scope.launch { app.notes.deleteForever(id) }; confirm = null }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Отмена") } })
    }
}

@Composable
private fun SecurityPage() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    val requireUnlock = LocalRequireUnlock.current
    var has by remember { mutableStateOf(SecurityStore.hasPin(ctx)) }
    var bio by remember { mutableStateOf(SecurityStore.biometric(ctx)) }
    var setup by remember { mutableStateOf(false) }
    var removeConfirm by remember { mutableStateOf(false) }
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("PIN защищает отдельные заметки и приватные папки. Защищённые заметки скрыты в списках, виджетах и ленте. " +
            "Данные на диске не шифруются: PIN закрывает доступ через приложение.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!has) Button(onClick = { setup = true }) { Text("Задать PIN") }
        else {
            OutlinedButton(onClick = { requireUnlock { setup = true } }) { Text("Сменить PIN") }
            if (SecurityStore.biometricAvailable(ctx)) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Разблокировка отпечатком", Modifier.weight(1f)); Switch(bio, { bio = it; SecurityStore.setBiometric(ctx, it) })
            } else Text("Отпечаток пальца на этом устройстве не настроен.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { requireUnlock { removeConfirm = true } }) { Text("Удалить PIN", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (setup) PinSetupDialog(onDone = { setup = false; has = true }, onCancel = { setup = false })
    if (removeConfirm) AlertDialog(onDismissRequest = { removeConfirm = false }, title = { Text("Удалить PIN?") },
        text = { Text("Все защищённые заметки и приватные папки станут обычными.") },
        confirmButton = { TextButton(onClick = { scope.launch { app.notes.unlockEverything() }; SecurityStore.clear(ctx); has = false; removeConfirm = false }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { removeConfirm = false }) { Text("Отмена") } })
}

@Composable
private fun BackupPage(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(Backup.folder(ctx)) }
    var auto by remember { mutableStateOf(Backup.autoEnabled(ctx)) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var restored by remember { mutableStateOf(false) }
    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val ok = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { Backup.write(ctx, it) } }.isSuccess
            busy = false; toast(if (ok) "Резервная копия создана" else "Не удалось создать копию")
        }
    }
    val pickRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreUri = it }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            Backup.setFolder(ctx, uri); folder = uri
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            var ok = 0
            uris.forEach { u -> if (runCatching { Importer.import(ctx, u) }.getOrNull() != null) ok++ }
            toast("Импортировано заметок: $ok из ${uris.size}")
        }
    }

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Копия содержит все заметки, вложения, папки, теги, напоминания и историю. Вы сами выбираете, куда её сохранить.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Button(enabled = !busy, onClick = { create.launch("paper-backup-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(Date()) + ".zip") }) { Text(if (busy) "Создаю…" else "Создать копию") }
        }
        item { OutlinedButton(enabled = !busy, onClick = { pickRestore.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("Восстановить из копии") } }
        item {
            Text("Автокопии", style = MaterialTheme.typography.titleMedium)
            Text(folder?.let { "Папка выбрана: " + (it.lastPathSegment ?: it.toString()) } ?: "Папка не выбрана", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickTree.launch(null) }) { Text("Выбрать папку") }
                OutlinedButton(enabled = folder != null && !busy, onClick = { scope.launch { busy = true; val n = runCatching { Backup.writeToFolder(ctx) }.getOrNull(); busy = false; toast(if (n != null) "Сохранено: $n" else "Не удалось сохранить") } }) { Text("Сделать сейчас") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Раз в день (хранятся последние 7)", Modifier.weight(1f))
                Switch(auto, { v -> if (v && folder == null) toast("Сначала выберите папку") else { auto = v; Backup.setAuto(ctx, v) } })
            }
        }
        item {
            Text("Импорт", style = MaterialTheme.typography.titleMedium)
            Text("Текстовые файлы .txt, .md и заметки Sofi в формате .json.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { import.launch(arrayOf("text/*", "application/json", "application/octet-stream")) }) { Text("Импортировать файлы") }
        }
    }
    restoreUri?.let { u ->
        AlertDialog(onDismissRequest = { restoreUri = null }, title = { Text("Восстановить из копии?") },
            text = { Text("Текущие заметки будут заменены содержимым копии. Приложение закроется, откройте его снова.") },
            confirmButton = { TextButton(onClick = {
                restoreUri = null
                scope.launch { busy = true; val ok = runCatching { ctx.contentResolver.openInputStream(u)!!.use { Backup.restore(ctx, it) } }.getOrDefault(false); busy = false
                    if (ok) restored = true else toast("Это не резервная копия Sofi") }
            }) { Text("Заменить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Отмена") } })
    }
    if (restored) AlertDialog(onDismissRequest = {}, title = { Text("Готово") }, text = { Text("Копия восстановлена. Откройте приложение снова.") },
        confirmButton = { TextButton(onClick = { Backup.restartApp() }) { Text("Закрыть") } })
}
