package app.paper.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import app.paper.backgrounds.Contrast
import app.paper.backgrounds.PaperBackgrounds
import app.paper.media.AttachmentStore
import app.paper.media.ImageLoader
import app.paper.score.ScoreBackgrounds
import app.paper.score.ScoreSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A resolved note background: either a bundled texture (res) or a user photo (bitmap). */
data class BgInfo(val res: Int?, val bitmap: ImageBitmap?, val isDark: Boolean, val busy: Boolean, val align: Alignment = Alignment.Center) {
    val defaultText: Color get() = if (isDark) Color(0xFFF2EEE6) else Color(0xFF211C16)
}

/** id: catalog id, "custom:<file>" for a user photo stored with the note, or null. */
@Composable
fun rememberBg(noteId: String, id: String?): BgInfo? {
    if (id == null) return null
    val cat = PaperBackgrounds.byId(id) ?: ScoreBackgrounds.byId(id)
    if (id.startsWith("scorefile:")) {
        // свой фон партитуры: показываем выбранный кусок картинки (верх, середина или низ)
        val ctx = LocalContext.current
        val info by produceState<BgInfo?>(null, id) {
            value = withContext(Dispatchers.IO) {
                val f = ScoreSettings.file(ctx, ScoreSettings.nameOf(id))
                val b = ImageLoader.load(f, 1080) ?: return@withContext null
                val small = Bitmap.createScaledBitmap(b.asAndroidBitmap(), 8, 8, true)
                var sum = 0f
                for (x in 0 until 8) for (y in 0 until 8) sum += Contrast.luminance(Color(small.getPixel(x, y)))
                val a = when (ScoreSettings.partOf(id)) { 0 -> Alignment.TopCenter; 2 -> Alignment.BottomCenter; else -> Alignment.Center }
                BgInfo(null, b, sum / 64f < 0.35f, true, a)
            }
        }
        return info
    }
    if (cat != null) return remember(id) { BgInfo(cat.res, null, cat.isDark, cat.busy) }
    if (!id.startsWith("custom:")) return null
    val ctx = LocalContext.current
    val info by produceState<BgInfo?>(null, noteId, id) {
        value = withContext(Dispatchers.IO) {
            val f = File(AttachmentStore.dir(ctx, noteId), id.removePrefix("custom:"))
            val b = ImageLoader.load(f, 1080) ?: return@withContext null
            val small = Bitmap.createScaledBitmap(b.asAndroidBitmap(), 8, 8, true)
            var sum = 0f
            for (x in 0 until 8) for (y in 0 until 8) sum += Contrast.luminance(Color(small.getPixel(x, y)))
            BgInfo(null, b, sum / 64f < 0.35f, true)
        }
    }
    return info
}

@Composable
fun BgImage(b: BgInfo, modifier: Modifier) {
    if (b.res != null) Image(painterResource(b.res), null, modifier, alignment = b.align, contentScale = ContentScale.Crop)
    else b.bitmap?.let { Image(it, null, modifier, alignment = b.align, contentScale = ContentScale.Crop) }
}
