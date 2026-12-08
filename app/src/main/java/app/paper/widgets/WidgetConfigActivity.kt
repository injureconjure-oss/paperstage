package app.paper.widgets

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.backgrounds.PaperBackgrounds
import app.paper.core.theme.PaperTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Shown when a widget is placed (and when it is reconfigured): content source, style, background, opacity, header, count. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val cls = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className ?: ""
        val kind = when { cls.endsWith("NoteWidgetProvider") -> "NOTE"; cls.endsWith("ListWidgetProvider") -> "LIST"; cls.endsWith("TasksWidgetProvider") -> "TASKS"; cls.endsWith("SheetWidgetProvider") -> "SHEET"; else -> "QUICK" }
        val app = application as PaperApp
        val settings = runBlocking { app.themeRepo.flow.first() }
        enableEdgeToEdge()
        setContent {
            PaperTheme(settings) {
                val scope = rememberCoroutineScope()
                ConfigScreen(kind, WidgetConfigStore.get(this, id), app) { cfg ->
                    scope.launch {
                        WidgetConfigStore.put(this@WidgetConfigActivity, id, cfg)
                        Widgets.updateOne(applicationContext, id, kind)
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                        finish()
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigScreen(kind: String, initial: WidgetConfig, app: PaperApp, onSave: (WidgetConfig) -> Unit) {
    var cfg by remember { mutableStateOf(initial) }
    val notes by app.db.notes().observe("").collectAsState(emptyList())
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text("Настройка виджета", style = MaterialTheme.typography.headlineLarge) }
            if (kind == "NOTE") {
                item { Text("Заметка", style = MaterialTheme.typography.titleMedium) }
                if (notes.isEmpty()) item { Text("Сначала создайте заметку в приложении.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(notes, key = { it.id }) { n ->
                    val sel = cfg.noteId == n.id
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .border(if (sel) 2.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .clickable { cfg = cfg.copy(noteId = n.id) }.padding(12.dp)) {
                        Text(n.title.ifBlank { "Без названия" }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        if (n.preview.isNotBlank()) Text(n.preview.replace('\n', ' '), maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (kind == "SHEET") {
                item {
                    Text("Что показывать", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("TEXT" to "Цитата", "DATE" to "Дата", "CALENDAR" to "Календарь").forEach { (k, t) ->
                            FilterChip(selected = cfg.mode == k, onClick = { cfg = cfg.copy(mode = k) }, label = { Text(t) })
                        }
                    }
                }
                if (cfg.mode == "TEXT") item {
                    OutlinedTextField(cfg.text, { cfg = cfg.copy(text = it) }, label = { Text("Текст на листке") }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth())
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Фон из приложения (Ещё → Оформление → Фон главного экрана)", Modifier.weight(1f))
                        Switch(checked = cfg.useAppBg, onCheckedChange = { cfg = cfg.copy(useAppBg = it) })
                    }
                }
                if (!cfg.useAppBg) item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(PaperBackgrounds.all, key = { it.id }) { b ->
                            val sel = cfg.bgId == b.id
                            Image(painterResource(b.res), b.name, Modifier.width(64.dp).height(90.dp).clip(RoundedCornerShape(10.dp))
                                .border(if (sel) 2.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                .clickable { cfg = cfg.copy(bgId = b.id) }, contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
            if (kind == "LIST") item {
                Text("Что показывать", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = cfg.source == "RECENT", onClick = { cfg = cfg.copy(source = "RECENT") }, label = { Text("Последние") })
                    FilterChip(selected = cfg.source == "PINNED", onClick = { cfg = cfg.copy(source = "PINNED") }, label = { Text("Закреплённые") })
                }
            }
            if (kind == "LIST" || kind == "TASKS") item {
                Text("Количество: ${cfg.count}", style = MaterialTheme.typography.titleMedium)
                Slider(value = cfg.count.toFloat(), onValueChange = { cfg = cfg.copy(count = it.toInt()) }, valueRange = 1f..10f, steps = 8)
            }
            if (kind != "SHEET") item {
                Text("Оформление", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("LIGHT" to "Светлый", "DARK" to "Тёмный", "PAPER" to "Бумага").forEach { (k, t) ->
                        FilterChip(selected = cfg.style == k, onClick = { cfg = cfg.copy(style = k) }, label = { Text(t) })
                    }
                }
            }
            if (cfg.style == "PAPER" && kind != "SHEET") item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(PaperBackgrounds.all.filter { !it.busy }, key = { it.id }) { b ->
                        val sel = cfg.bgId == b.id
                        Image(painterResource(b.res), b.name, Modifier.width(64.dp).height(90.dp).clip(RoundedCornerShape(10.dp))
                            .border(if (sel) 2.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .clickable { cfg = cfg.copy(bgId = b.id) }, contentScale = ContentScale.Crop)
                    }
                }
            }
            item {
                Text("Прозрачность фона: ${100 - cfg.alpha}%", style = MaterialTheme.typography.titleMedium)
                Slider(value = cfg.alpha.toFloat(), onValueChange = { cfg = cfg.copy(alpha = it.toInt()) }, valueRange = 20f..100f)
            }
            if (kind != "SHEET") item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (kind == "QUICK") "Показывать подписи" else "Показывать заголовок Sofi", Modifier.weight(1f))
                    Switch(checked = cfg.header, onCheckedChange = { cfg = cfg.copy(header = it) })
                }
            }
        }
        Button(onClick = { onSave(cfg) }, enabled = kind != "NOTE" || cfg.noteId != null, modifier = Modifier.fillMaxWidth().padding(20.dp)) { Text("Готово") }
    }
}
