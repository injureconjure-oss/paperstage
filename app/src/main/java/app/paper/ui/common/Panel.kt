package app.paper.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import app.paper.PaperApp
import app.paper.media.ImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Картинка-текстура для панелей: из каталога бумаги или своя загруженная. */
@Composable
private fun rememberPanelTex(ui: UiPrefs): BgInfo? {
    val ctx = LocalContext.current
    val id = ui.panelTex
    val cat = if (id != null && !id.startsWith("file:")) rememberBg("panel", id) else null
    val own by produceState<BgInfo?>(null, id, ui.panelTexVer) {
        value = if (id != null && id.startsWith("file:")) withContext(Dispatchers.IO) {
            ImageLoader.load(File(ctx.filesDir, id.removePrefix("file:")), 1080)?.let { BgInfo(null, it, false, false) }
        } else null
    }
    return cat ?: own
}

/** Заливка панели по настройкам «Оформление → Панели». Рисуется под содержимым. */
@Composable
fun PanelFill(modifier: Modifier = Modifier) {
    val ui = (LocalContext.current.applicationContext as PaperApp).ui
    val base = MaterialTheme.colorScheme.surfaceVariant
    when (ui.panelMode) {
        "clear" -> {}
        "glass" -> Box(modifier.background(base.copy(alpha = ui.panelAlpha)))
        "color" -> Box(modifier.background(Color(ui.panelColor).copy(alpha = ui.panelAlpha)))
        "texture" -> {
            val tex = rememberPanelTex(ui)
            Box(modifier.background(base.copy(alpha = if (tex == null) 1f else 0f))) {
                if (tex != null) BgImage(tex, Modifier.matchParentSize().alpha(ui.panelAlpha))
            }
        }
        else -> Box(modifier.background(base))
    }
}

/** Плитка/панель с заливкой из настроек. Содержимое рисуется поверх. */
@Composable
fun PanelSurface(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(0), content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clip(shape)) {
        PanelFill(Modifier.matchParentSize())
        content()
    }
}
