package app.paper.ui.score

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.core.theme.LocalCardRadius
import app.paper.score.ScoreBackgrounds
import app.paper.score.ScoreSettings
import app.paper.ui.common.BgImage
import app.paper.ui.common.rememberBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Настройки шаблона «Личная партитура»: фон для новых партитур, свои картинки, какой кусок картинки показывать. */
@Composable
fun ScoreSettingsPage() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    var cur by remember { mutableStateOf(ScoreSettings.bgId(app)) }
    var customs by remember { mutableStateOf(ScoreSettings.customNames(ctx)) }
    val isCustom = cur.startsWith("scorefile:")
    val part = if (isCustom) ScoreSettings.partOf(cur) else 1
    var dim by remember { mutableFloatStateOf(ScoreSettings.dim(app)) }
    var panel by remember { mutableFloatStateOf(ScoreSettings.panel(app)) }

    fun choose(id: String) { cur = id; ScoreSettings.setBgId(app, id) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) { ScoreSettings.importCustom(ctx, uri) }
            if (name != null) { customs = ScoreSettings.customNames(ctx); choose(ScoreSettings.customId(name, 1)) }
        }
    }

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text("Этот фон получают новые партитуры. У уже созданной фон меняется кнопкой палитры внутри заметки, там же есть раздел «Фоны партитуры».",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            val r = LocalCardRadius.current.dp
            val bg = rememberBg("score", cur)
            Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(r)).border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(r))
                .background(MaterialTheme.colorScheme.surfaceVariant)) {
                if (bg != null) {
                    BgImage(bg, Modifier.matchParentSize())
                    if (dim > 0f) Box(Modifier.matchParentSize().background((if (bg.isDark) Color.Black else Color.White).copy(alpha = dim)))
                    Box(
                        Modifier.align(Alignment.Center).padding(20.dp).clip(RoundedCornerShape(16.dp))
                            .background((if (bg.isDark) Color(0xFF101010) else Color(0xFFFAFAFA)).copy(alpha = panel)).padding(14.dp)
                    ) { Text("Так будет читаться текст партитуры", color = if (bg.isDark) Color(0xFFF2EEE6) else Color(0xFF211C16)) }
                }
            }
        }
        item {
            Text("Читаемость текста на фоне", style = MaterialTheme.typography.titleMedium)
            Text("Затемнение фона: ${(dim * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(value = dim, onValueChange = { dim = it; ScoreSettings.setDim(app, it) }, valueRange = 0f..0.9f)
            Text("Стекло под текстом: ${(panel * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(value = panel, onValueChange = { panel = it; ScoreSettings.setPanel(app, it) }, valueRange = 0f..0.9f)
            Text("Это получают новые партитуры. В готовой заметке то же самое регулируется кнопкой палитры.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        item { Text("Встроенные", style = MaterialTheme.typography.titleMedium) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(ScoreBackgrounds.all, key = { it.id }) { b -> BgThumb(b.id, cur == b.id) { choose(b.id) } }
            }
        }
        item { Text("Мои картинки", style = MaterialTheme.typography.titleMedium) }
        item {
            Button(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(Icons.Outlined.AddPhotoAlternate, null); Spacer(Modifier.width(6.dp)); Text("Загрузить свою")
            }
        }
        if (customs.isNotEmpty()) item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(customs, key = { it }) { n ->
                    val id = ScoreSettings.customId(n, if (cur.startsWith("scorefile:") && ScoreSettings.nameOf(cur) == n) part else 1)
                    BgThumb(id, cur.startsWith("scorefile:") && ScoreSettings.nameOf(cur) == n) { choose(id) }
                }
            }
        }
        if (isCustom) {
            item {
                Text("Какой кусок картинки показывать", style = MaterialTheme.typography.titleMedium)
                Text("Партитура показывает только часть картинки: остальное обрезается.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Верх", 1 to "Середина", 2 to "Низ").forEach { (p, t) ->
                        FilterChip(selected = part == p, onClick = { choose(ScoreSettings.customId(ScoreSettings.nameOf(cur), p)) }, label = { Text(t) })
                    }
                }
                TextButton(onClick = {
                    val n = ScoreSettings.nameOf(cur)
                    ScoreSettings.deleteCustom(ctx, n); customs = ScoreSettings.customNames(ctx); choose(ScoreBackgrounds.DEFAULT)
                }) { Text("Удалить эту картинку", color = MaterialTheme.colorScheme.error) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun BgThumb(id: String, selected: Boolean, onClick: () -> Unit) {
    val bg = rememberBg("score", id)
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.width(80.dp).height(110.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
        .border(if (selected) 2.dp else 0.5.dp, MaterialTheme.colorScheme.primary.copy(if (selected) 1f else .3f), shape)
        .clickable(onClick = onClick)) {
        if (bg != null) BgImage(bg, Modifier.matchParentSize())
    }
}
