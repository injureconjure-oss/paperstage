package app.paper.ui.appearance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.paper.backgrounds.PaperBackgrounds
import app.paper.core.theme.*

private val accents = listOf(0xFF3B4A5E, 0xFF2F5C8F, 0xFF2A7F8E, 0xFF3E7C59, 0xFFA2623A, 0xFFC0392B, 0xFF7A1F2B, 0xFF6B4C9A, 0xFFD9A79B, 0xFFE8C547)

/** Theme editor. Everything changes a draft shown in a live preview; nothing is applied until "Применить". */
@Composable
fun AppearanceScreen(current: ThemeSettings, onApply: (ThemeSettings) -> Unit, embedded: Boolean = false) {
    var draft by remember(current) { mutableStateOf(current) }
    val changed = draft != current
    LazyColumn(if (embedded) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (!embedded) item { Text("Оформление", style = MaterialTheme.typography.headlineLarge) }
        item {
            Text("Предпросмотр", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            PaperTheme(draft, applySystemBars = false) { Preview() }
        }
        if (changed) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onApply(draft) }) { Text("Применить") }
                TextButton(onClick = { draft = current }) { Text("Отмена") }
            }
        }
        item {
            Text("Тема", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(PaperPalettes.all) { p ->
                    val sel = draft.paletteId == p.id
                    Column(Modifier.width(96.dp).clip(RoundedCornerShape(14.dp)).background(p.surface)
                        .border(if (sel) 2.dp else 0.5.dp, if (sel) p.accent else p.outline, RoundedCornerShape(14.dp))
                        .clickable { draft = draft.copy(paletteId = p.id) }.padding(10.dp)) {
                        Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp)).background(p.surfaceVariant))
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.width(40.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.accent))
                        Spacer(Modifier.height(6.dp))
                        Text(p.name, style = MaterialTheme.typography.labelSmall, color = p.onSurface)
                    }
                }
            }
        }
        item {
            Text("Светлая или тёмная", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ThemeMode.values().toList()) { m -> FilterChip(selected = draft.mode == m, onClick = { draft = draft.copy(mode = m) }, label = { Text(m.title) }) }
            }
        }
        item {
            Text("Цвет акцентов", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                item { FilterChip(selected = draft.accent == null, onClick = { draft = draft.copy(accent = null) }, label = { Text("Из темы") }) }
                items(accents) { c ->
                    val sel = draft.accent == c
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                        .border(if (sel) 3.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { draft = draft.copy(accent = c) })
                }
            }
        }
        item {
            Text("Скругление карточек: ${draft.radius}", style = MaterialTheme.typography.titleMedium)
            Slider(value = draft.radius.toFloat(), onValueChange = { draft = draft.copy(radius = it.toInt()) }, valueRange = 4f..32f)
        }
        item {
            Text("Стиль карточек", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = draft.cardStyle == "FILLED", onClick = { draft = draft.copy(cardStyle = "FILLED") }, label = { Text("Заливка") })
                FilterChip(selected = draft.cardStyle == "OUTLINED", onClick = { draft = draft.copy(cardStyle = "OUTLINED") }, label = { Text("Контур") })
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Повышенная контрастность", Modifier.weight(1f))
                Switch(checked = draft.contrast == 1, onCheckedChange = { draft = draft.copy(contrast = if (it) 1 else 0) })
            }
        }
        item {
            Text("Фон главного экрана", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item { FilterChip(selected = draft.homeBg == null, onClick = { draft = draft.copy(homeBg = null) }, label = { Text("Нет") }) }
                items(PaperBackgrounds.all, key = { it.id }) { b ->
                    val sel = draft.homeBg == b.id
                    Image(painterResource(b.res), b.name, Modifier.width(56.dp).height(80.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (sel) 2.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                        .clickable { draft = draft.copy(homeBg = b.id) }, contentScale = ContentScale.Crop)
                }
            }
        }
        item {
            TextButton(onClick = { draft = ThemeSettings() }) { Text("Сбросить к стандартной теме") }
            Text("Фон каждой заметки меняется отдельно: значок палитры внутри заметки.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Preview() {
    val r = LocalCardRadius.current.dp
    Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(r), border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)) {
        Column(Modifier.padding(16.dp)) {
            Text("Paper", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(10.dp))
            val filled = LocalCardStyle.current != "OUTLINED"
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(r))
                .background(if (filled) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(r)).padding(14.dp)) {
                Text("Название заметки", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("Первые строки текста заметки появятся здесь.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = {}) { Text("Новая заметка") }
        }
    }
}
