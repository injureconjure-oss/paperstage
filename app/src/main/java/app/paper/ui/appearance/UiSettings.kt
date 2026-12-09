package app.paper.ui.appearance

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.backgrounds.PaperBackgrounds
import app.paper.ui.common.PanelSurface
import app.paper.ui.common.UiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val panelColors = listOf(0xFF2A2A2AL, 0xFF000000L, 0xFFFFFFFFL, 0xFF3B4A5E, 0xFF2F5C8F, 0xFF2A7F8E, 0xFF3E7C59, 0xFFA2623A, 0xFFC0392B, 0xFF7A1F2B, 0xFF6B4C9A, 0xFFD9A79B, 0xFFE8C547)

/** Возвращает функцию «выбрать свою картинку для панелей»: копирует файл в память приложения и включает режим текстуры. */
@Composable
private fun rememberTexturePicker(ui: UiPrefs): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)!!.use { i -> File(ctx.filesDir, "panel_tex.jpg").outputStream().use { o -> i.copyTo(o) } }
                }.isSuccess
            }
            if (ok) { ui.putPanelTex("file:panel_tex.jpg"); ui.putPanelMode("texture") }
            else Toast.makeText(ctx, "Не удалось загрузить картинку", Toast.LENGTH_LONG).show()
        }
    }
    return { launcher.launch("image/*") }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Разделы настроек: стартовый экран, что на карточках, кнопки на странице заметок, стикеры страницы, вид панелей. */
fun LazyListScope.uiSettingsItems() {
    item { UiSettingsBody() }
}

@Composable
private fun UiSettingsBody() {
    val ui = (LocalContext.current.applicationContext as PaperApp).ui
    val pickTexture = rememberTexturePicker(ui)
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // ---- стартовый экран
        Column {
            Text("Что открывать при запуске", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = ui.startPage == "dash", onClick = { ui.setStart("dash") }, label = { Text("Лента") })
                FilterChip(selected = ui.startPage == "notes", onClick = { ui.setStart("notes") }, label = { Text("Заметки") })
                FilterChip(selected = ui.startPage == "new", onClick = { ui.setStart("new") }, label = { Text("Новая заметка") })
            }
        }
        // ---- карточки
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Что показывать на карточках заметок", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            SwitchRow("Название", ui.cardTitle) { ui.putCardTitle(it) }
            SwitchRow("Текст", ui.cardText) { ui.putCardText(it) }
            SwitchRow("Дата", ui.cardDate) { ui.putCardDate(it) }
            Spacer(Modifier.height(8.dp))
            Text("Если карточка стала стикером (внешнее оформление)", style = MaterialTheme.typography.titleSmall)
            Text("По умолчанию на стикере ничего не пишется, виден только сам стикер.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SwitchRow("Название на стикере", ui.frameTitle) { ui.putFrameTitle(it) }
            SwitchRow("Текст на стикере", ui.frameText) { ui.putFrameText(it) }
            SwitchRow("Дата на стикере", ui.frameDate) { ui.putFrameDate(it) }
        }
        // ---- страница заметок
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Страница «Заметки»", style = MaterialTheme.typography.titleMedium)
            SwitchRow("Показывать стикеры-коллаж", ui.homeStickersOn) { ui.putHomeStickersOn(it) }
            SwitchRow("Стикеры прокручиваются вместе с заметками", ui.homeStickersScroll) { ui.putHomeStickersScroll(it) }
            SwitchRow("Стикеры под карточками заметок", ui.homeStickersBehind) { ui.putHomeStickersBehind(it) }
            Text("Стикеры ставятся значком смайла в шапке страницы. Булавки и скрепки можно крепить прямо на карточки.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Кнопки «Партитура» и «Новая» переносятся: нажмите и удерживайте, затем тяните.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { ui.resetFabs() }) { Text("Вернуть кнопки на место") }
        }
        // ---- фон экранов
        Column {
            Text("Фон экранов", style = MaterialTheme.typography.titleMedium)
            Text("Виден, когда в «Оформлении» выбрана картинка фона.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(Triple("normal", "Обычный", 0.55f), Triple("glass", "Стекло", 0.3f), Triple("darkglass", "Тёмное стекло", 0.5f),
                    Triple("half", "Полупрозрачный", 0.3f), Triple("clear", "Прозрачный", 0f))) { (k, t, d) ->
                    FilterChip(selected = ui.bgMode == k, onClick = { ui.putBgMode(k, d) }, label = { Text(t) })
                }
            }
            Text("Затемнение: ${(ui.bgDim * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(value = ui.bgDim, onValueChange = { ui.putBgDim(it) }, valueRange = 0f..0.9f)
        }
        // ---- панели
        Column {
            Text("Нижнее меню и плитки быстрых действий", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("solid" to "Обычный", "glass" to "Полупрозрачный", "clear" to "Прозрачный", "color" to "Цвет", "texture" to "Текстура")) { (k, t) ->
                    FilterChip(selected = ui.panelMode == k, onClick = { ui.putPanelMode(k) }, label = { Text(t) })
                }
            }
            if (ui.panelMode == "glass" || ui.panelMode == "color" || ui.panelMode == "texture") {
                Spacer(Modifier.height(8.dp))
                Text("Непрозрачность: ${(ui.panelAlpha * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(value = ui.panelAlpha, onValueChange = { ui.putPanelAlpha(it) }, valueRange = 0.05f..1f)
            }
            if (ui.panelMode == "color") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(panelColors) { c ->
                        val sel = ui.panelColor == c
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                            .border(if (sel) 3.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable { ui.putPanelColor(c) })
                    }
                }
                var hex by remember { mutableStateOf("") }
                OutlinedTextField(hex, { v ->
                    hex = v
                    val t = v.trim().removePrefix("#")
                    if (t.length == 6) t.toLongOrNull(16)?.let { ui.putPanelColor(0xFF000000L or it) }
                }, singleLine = true, label = { Text("Свой цвет, например #1E2A3A") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            if (ui.panelMode == "texture") {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = pickTexture) { Text("Загрузить свою картинку") }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(PaperBackgrounds.all, key = { it.id }) { b ->
                        val sel = ui.panelTex == b.id
                        Image(painterResource(b.res), b.name, Modifier.width(56.dp).height(56.dp).clip(RoundedCornerShape(10.dp))
                            .border(if (sel) 2.dp else 0.5.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .clickable { ui.putPanelTex(b.id) }, contentScale = ContentScale.Crop)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Так выглядит панель:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            // под панелью показываем фон-шахматку, чтобы было видно прозрачность
            Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(14.dp)).background(previewBack)) {
                PanelSurface(Modifier.fillMaxSize(), RoundedCornerShape(14.dp)) {
                    Text("Заметка · Аудио · Фото", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

private val previewBack = Color(0xFF8A9A5B)
