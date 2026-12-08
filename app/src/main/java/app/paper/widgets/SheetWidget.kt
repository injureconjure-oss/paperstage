package app.paper.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.RemoteViews
import app.paper.PaperApp
import app.paper.R
import app.paper.backgrounds.PaperBackground
import app.paper.backgrounds.PaperBackgrounds
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Виджет «Листок»: красивый лист с фоном из приложения и цитатой, датой или календарём месяца. */
class SheetWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = async { ids.forEach { runCatching { SheetWidget.render(ctx, mgr, it) } } }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: Bundle) = async { runCatching { SheetWidget.render(ctx, mgr, id) } }
    override fun onDeleted(ctx: Context, ids: IntArray) = WidgetConfigStore.remove(ctx, ids)
}

object SheetWidget {
    private val ru: Locale = Locale.forLanguageTag("ru")

    suspend fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
        val cfg = WidgetConfigStore.get(ctx, id)
        val app = ctx.applicationContext as PaperApp
        val bgId = if (cfg.useAppBg) (app.themeRepo.flow.first().homeBg ?: cfg.bgId) else cfg.bgId
        val bmp = draw(ctx, mgr, id, cfg, PaperBackgrounds.byId(bgId))
        val rv = RemoteViews(ctx.packageName, R.layout.widget_sheet)
        rv.setImageViewBitmap(R.id.w_bg, bmp)
        rv.setOnClickPendingIntent(R.id.w_root, WidgetIntents.launch(ctx, "DASH"))
        mgr.updateAppWidget(id, rv)
    }

    private fun draw(ctx: Context, mgr: AppWidgetManager, id: Int, cfg: WidgetConfig, bg: PaperBackground?): Bitmap {
        var (w, h) = WidgetStyle.sizePx(ctx, mgr, id)
        val k = min(1f, sqrt(900_000f / (w * h)))
        w = max(48, (w * k).toInt()); h = max(48, (h * k).toInt())
        val dens = ctx.resources.displayMetrics.density * k
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = 22f * dens
        val shape = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Path.Direction.CW) }
        val dark = bg?.isDark ?: false

        // фон: картинка из приложения (или бумажный цвет), обрезанная по форме листка
        c.save(); c.clipPath(shape)
        val tex = bg?.let { WidgetStyle.decode(ctx, it.res, max(w, h)) }
        if (tex != null) {
            val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (cfg.alpha.coerceIn(20, 100) * 2.55f).toInt() }
            val sc = max(w / tex.width.toFloat(), h / tex.height.toFloat())
            val sw = w / sc; val sh = h / sc
            val l = (tex.width - sw) / 2f; val t = (tex.height - sh) / 2f
            c.drawBitmap(tex, Rect(l.toInt(), t.toInt(), (l + sw).toInt(), (t + sh).toInt()), Rect(0, 0, w, h), p)
            tex.recycle()
        } else c.drawColor(Color.rgb(247, 244, 238))
        if (bg?.busy == true) c.drawColor(if (dark) Color.argb(0x66, 0, 0, 0) else Color.argb(0x80, 255, 255, 255))
        c.restore()
        c.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * dens; color = Color.argb(0x26, 0, 0, 0) })

        val ink = if (dark) 0xFFF2EEE6.toInt() else 0xFF211C16.toInt()
        val pad = 16f * dens
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; typeface = Typeface.SERIF }
        when (cfg.mode) {
            "DATE" -> {
                val now = Date()
                val day = SimpleDateFormat("EEEE", ru).format(now).uppercase(ru)
                val date = SimpleDateFormat("d MMMM", ru).format(now)
                tp.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                var size = 34f * dens
                tp.textSize = size
                while ((tp.measureText(day) > w - 2 * pad || tp.measureText(date) > w - 2 * pad) && size > 10f * dens) { size -= 1f * dens; tp.textSize = size }
                c.drawText(date, pad, h - pad, tp)
                c.drawText(day, pad, h - pad - size * 1.15f, tp)
            }
            "CALENDAR" -> drawCalendar(c, tp, w, h, pad, dens, ink)
            else -> {
                val text = cfg.text.ifBlank { "Нажмите и удерживайте виджет, чтобы написать свой текст" }
                val maxW = (w - 2 * pad).toInt().coerceAtLeast(10)
                val maxH = h - 2 * pad
                fun build(sz: Float): StaticLayout {
                    tp.textSize = sz
                    return StaticLayout.Builder.obtain(text, 0, text.length, tp, maxW).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.1f).build()
                }
                var size = 34f * dens
                var layout = build(size)
                while (layout.height > maxH && size > 11f * dens) { size -= 1.5f * dens; layout = build(size) }
                c.save(); c.translate(pad, (h - layout.height) / 2f); layout.draw(c); c.restore()
            }
        }
        return bmp
    }

    private fun drawCalendar(c: Canvas, tp: TextPaint, w: Int, h: Int, pad: Float, dens: Float, ink: Int) {
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val title = SimpleDateFormat("LLLL yyyy", ru).format(cal.time).uppercase(ru)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val first = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // понедельник = 0
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val rows = (first + days + 6) / 7
        val titleSize = min(15f * dens, (w - 2 * pad) / 12f)
        tp.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        tp.textSize = titleSize; tp.textAlign = Paint.Align.LEFT
        c.drawText(title, pad, pad + titleSize, tp)
        val top = pad + titleSize * 1.6f
        val cw = (w - 2 * pad) / 7f
        val rh = ((h - pad - top) / (rows + 1)).coerceAtLeast(8f)
        val ts = min(rh * 0.55f, cw * 0.5f)
        tp.textSize = ts; tp.textAlign = Paint.Align.CENTER
        val heads = listOf("П", "В", "С", "Ч", "П", "С", "В")
        tp.typeface = Typeface.SERIF
        tp.color = Color.argb(0xAA, Color.red(ink), Color.green(ink), Color.blue(ink))
        heads.forEachIndexed { i, s -> c.drawText(s, pad + cw * (i + .5f), top + rh * .5f + ts * .35f, tp) }
        val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(229, 83, 75) }
        for (d in 1..days) {
            val idx = first + d - 1
            val col = idx % 7; val row = idx / 7
            val cx = pad + cw * (col + .5f); val cy = top + rh * (row + 1.5f)
            if (d == today) {
                c.drawCircle(cx, cy, min(cw, rh) * .45f, circle)
                tp.color = Color.WHITE
            } else tp.color = if (col >= 5) Color.argb(0xAA, Color.red(ink), Color.green(ink), Color.blue(ink)) else ink
            c.drawText(d.toString(), cx, cy + ts * .35f, tp)
        }
    }
}
