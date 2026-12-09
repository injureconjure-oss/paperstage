package app.paper.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Build
import app.paper.MainActivity
import app.paper.R
import app.paper.backgrounds.PaperBackgrounds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** style: PAPER (texture), LIGHT or DARK. alpha: 20..100 (% opacity of the background). */
data class WidgetConfig(
    val style: String = "LIGHT", val bgId: String = "nat_ivory", val alpha: Int = 100,
    val header: Boolean = true, val count: Int = 5, val source: String = "RECENT", val noteId: String? = null,
    /** Листок: TEXT (цитата), DATE (число) или CALENDAR (месяц); useAppBg – фон из «Оформление → Фон главного экрана» */
    val mode: String = "TEXT", val text: String = "", val useAppBg: Boolean = true
)

object WidgetConfigStore {
    private fun prefs(c: Context) = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    fun get(c: Context, id: Int): WidgetConfig = try {
        val o = JSONObject(prefs(c).getString("w$id", null) ?: "")
        WidgetConfig(o.optString("style", "LIGHT"), o.optString("bg", "nat_ivory"), o.optInt("alpha", 100), o.optBoolean("header", true),
            o.optInt("count", 5), o.optString("source", "RECENT"), if (o.isNull("note")) null else o.optString("note", null),
            o.optString("mode", "TEXT"), o.optString("text", ""), o.optBoolean("appbg", true))
    } catch (e: Exception) { WidgetConfig() }
    fun put(c: Context, id: Int, w: WidgetConfig) {
        val o = JSONObject().put("style", w.style).put("bg", w.bgId).put("alpha", w.alpha).put("header", w.header)
            .put("count", w.count).put("source", w.source).put("note", w.noteId ?: JSONObject.NULL)
            .put("mode", w.mode).put("text", w.text).put("appbg", w.useAppBg)
        prefs(c).edit().putString("w$id", o.toString()).apply()
    }
    fun remove(c: Context, ids: IntArray) { prefs(c).edit().apply { ids.forEach { remove("w$it") } }.apply() }
}

object WidgetStyle {
    class Colors(val text: Int, val sub: Int)
    private val bgDark = 0xFF14171C.toInt(); private val bgLight = 0xFFF7F4EE.toInt()

    fun colors(c: WidgetConfig): Colors {
        val dark = when (c.style) { "DARK" -> true; "PAPER" -> PaperBackgrounds.byId(c.bgId)?.isDark ?: false; else -> false }
        return if (dark) Colors(0xFFF2EEE6.toInt(), 0xFFB5AFA5.toInt()) else Colors(0xFF211C16.toInt(), 0xFF6F685D.toInt())
    }

    fun sizePx(ctx: Context, mgr: AppWidgetManager, id: Int): Pair<Int, Int> {
        val o = mgr.getAppWidgetOptions(id); val d = ctx.resources.displayMetrics.density
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(60)
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 150).coerceAtLeast(40)
        return (w * d).toInt() to (h * d).toInt()
    }

    /** Renders the rounded background (texture or solid, with the chosen opacity) at the widget's real size. */
    fun background(ctx: Context, mgr: AppWidgetManager, id: Int, cfg: WidgetConfig): Bitmap {
        var (w, h) = sizePx(ctx, mgr, id)
        val k = min(1f, sqrt(900_000f / (w * h))); w = max(32, (w * k).toInt()); h = max(32, (h * k).toInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
        val r = 18f * ctx.resources.displayMetrics.density * k
        c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Path.Direction.CW) })
        val a = (cfg.alpha.coerceIn(20, 100) * 2.55f).toInt()
        val tex = if (cfg.style == "PAPER") PaperBackgrounds.byId(cfg.bgId)?.let { decode(ctx, it.res, max(w, h)) } else null
        if (tex != null) {
            val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = a }
            val sc = max(w / tex.width.toFloat(), h / tex.height.toFloat())
            val sw = w / sc; val sh = h / sc
            val l = (tex.width - sw) / 2f; val t = (tex.height - sh) / 2f
            c.drawBitmap(tex, Rect(l.toInt(), t.toInt(), (l + sw).toInt(), (t + sh).toInt()), Rect(0, 0, w, h), p)
            tex.recycle()
        } else {
            val base = if (cfg.style == "DARK") bgDark else bgLight
            c.drawColor(Color.argb(a, Color.red(base), Color.green(base), Color.blue(base)))
        }
        return bmp
    }

    fun decode(ctx: Context, res: Int, target: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(ctx.resources, res, o)
        var s = 1; while (max(o.outWidth, o.outHeight) / (s * 2) >= target) s *= 2
        return BitmapFactory.decodeResource(ctx.resources, res, BitmapFactory.Options().apply { inSampleSize = s })
    }
}

object WidgetIntents {
    /** Opens the app with an action: NEW, AUDIO, PHOTO, CHECKLIST, OPEN(noteId) or DASH. */
    fun launch(ctx: Context, action: String, noteId: String? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).setAction("app.paper.LAUNCH").putExtra("act", action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        noteId?.let { i.putExtra("noteId", it) }
        return PendingIntent.getActivity(ctx, "$action:$noteId".hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    fun mutableFlag() = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
}

/** Runs [block] off the main thread while keeping the receiver alive. */
fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pr = goAsync()
    CoroutineScope(Dispatchers.IO).launch { try { block() } finally { pr.finish() } }
}

object Widgets {
    /** Refreshes every placed widget (called after notes change). */
    fun refreshAll(ctx: Context) {
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val mgr = AppWidgetManager.getInstance(app)
            mgr.getAppWidgetIds(ComponentName(app, NoteWidgetProvider::class.java)).forEach { runCatching { NoteWidgetProvider.render(app, mgr, it) } }
            listOf(ListWidgetProvider::class.java, TasksWidgetProvider::class.java).forEach { cls ->
                val ids = mgr.getAppWidgetIds(ComponentName(app, cls))
                if (ids.isNotEmpty()) mgr.notifyAppWidgetViewDataChanged(ids, R.id.list)
            }
        }
    }
    suspend fun updateOne(ctx: Context, id: Int, kind: String) {
        val mgr = AppWidgetManager.getInstance(ctx)
        when (kind) {
            "NOTE" -> NoteWidgetProvider.render(ctx, mgr, id)
            "LIST" -> ListWidgetProvider.render(ctx, mgr, id)
            "TASKS" -> TasksWidgetProvider.render(ctx, mgr, id)
            "SHEET" -> SheetWidget.render(ctx, mgr, id)
            else -> QuickWidgetProvider.render(ctx, mgr, id)
        }
    }
}
