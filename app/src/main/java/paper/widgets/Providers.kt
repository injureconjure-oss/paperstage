package app.paper.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import app.paper.MainActivity
import app.paper.PaperApp
import app.paper.R
import app.paper.database.NoteEntity
import app.paper.database.TaskRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.text.DateFormat
import java.util.Date

private fun app(ctx: Context) = ctx.applicationContext as PaperApp

class QuickWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = async { ids.forEach { render(ctx, mgr, it) } }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: Bundle) = async { render(ctx, mgr, id) }
    override fun onDeleted(ctx: Context, ids: IntArray) = WidgetConfigStore.remove(ctx, ids)

    companion object {
        suspend fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val cfg = WidgetConfigStore.get(ctx, id); val col = WidgetStyle.colors(cfg)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_quick)
            rv.setImageViewBitmap(R.id.w_bg, WidgetStyle.background(ctx, mgr, id, cfg))
            listOf(Triple(R.id.b_note, R.id.i_note, R.id.t_note) to "NEW", Triple(R.id.b_audio, R.id.i_audio, R.id.t_audio) to "AUDIO",
                Triple(R.id.b_photo, R.id.i_photo, R.id.t_photo) to "PHOTO", Triple(R.id.b_check, R.id.i_check, R.id.t_check) to "CHECKLIST").forEach { (ids, act) ->
                rv.setOnClickPendingIntent(ids.first, WidgetIntents.launch(ctx, act))
                rv.setInt(ids.second, "setColorFilter", col.text)
                rv.setTextColor(ids.third, col.text)
                rv.setViewVisibility(ids.third, if (cfg.header) View.VISIBLE else View.GONE)
            }
            mgr.updateAppWidget(id, rv)
        }
    }
}

class NoteWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = async { ids.forEach { render(ctx, mgr, it) } }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: Bundle) = async { render(ctx, mgr, id) }
    override fun onDeleted(ctx: Context, ids: IntArray) = WidgetConfigStore.remove(ctx, ids)

    companion object {
        suspend fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val cfg = WidgetConfigStore.get(ctx, id); val col = WidgetStyle.colors(cfg)
            val note: NoteEntity? = cfg.noteId?.let { app(ctx).db.notes().get(it) }?.takeIf { it.trashedAt == null }
            val rv = RemoteViews(ctx.packageName, R.layout.widget_note)
            rv.setImageViewBitmap(R.id.w_bg, WidgetStyle.background(ctx, mgr, id, cfg))
            rv.setViewVisibility(R.id.w_header, if (cfg.header) View.VISIBLE else View.GONE)
            rv.setTextColor(R.id.w_header, col.sub); rv.setTextColor(R.id.w_title, col.text)
            rv.setTextColor(R.id.w_body, col.text); rv.setTextColor(R.id.w_date, col.sub)
            if (note == null) {
                rv.setTextViewText(R.id.w_title, "Заметка недоступна"); rv.setTextViewText(R.id.w_body, "Нажмите, чтобы открыть Paper"); rv.setTextViewText(R.id.w_date, "")
                rv.setOnClickPendingIntent(R.id.w_root, WidgetIntents.launch(ctx, "DASH"))
            } else {
                rv.setTextViewText(R.id.w_title, note.title.ifBlank { "Без названия" })
                rv.setTextViewText(R.id.w_body, note.preview)
                rv.setTextViewText(R.id.w_date, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(note.updatedAt)))
                rv.setOnClickPendingIntent(R.id.w_root, WidgetIntents.launch(ctx, "OPEN", note.id))
            }
            mgr.updateAppWidget(id, rv)
        }
    }
}

private fun collection(ctx: Context, mgr: AppWidgetManager, id: Int, svc: Class<*>, header: String, empty: String,
                       template: android.app.PendingIntent, headerClick: android.app.PendingIntent) {
    val cfg = WidgetConfigStore.get(ctx, id); val col = WidgetStyle.colors(cfg)
    val rv = RemoteViews(ctx.packageName, R.layout.widget_list)
    rv.setImageViewBitmap(R.id.w_bg, WidgetStyle.background(ctx, mgr, id, cfg))
    rv.setViewVisibility(R.id.w_header, if (cfg.header) View.VISIBLE else View.GONE)
    rv.setTextViewText(R.id.w_header, header); rv.setTextColor(R.id.w_header, col.sub)
    rv.setTextViewText(R.id.w_empty, empty); rv.setTextColor(R.id.w_empty, col.sub)
    val si = Intent(ctx, svc).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    si.data = Uri.parse(si.toUri(Intent.URI_INTENT_SCHEME))
    @Suppress("DEPRECATION") rv.setRemoteAdapter(R.id.list, si)
    rv.setEmptyView(R.id.list, R.id.w_empty)
    rv.setPendingIntentTemplate(R.id.list, template)
    rv.setOnClickPendingIntent(R.id.w_header, headerClick)
    mgr.updateAppWidget(id, rv)
    mgr.notifyAppWidgetViewDataChanged(id, R.id.list)
}

class ListWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = async { ids.forEach { render(ctx, mgr, it) } }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: Bundle) = async { render(ctx, mgr, id) }
    override fun onDeleted(ctx: Context, ids: IntArray) = WidgetConfigStore.remove(ctx, ids)

    companion object {
        fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val cfg = WidgetConfigStore.get(ctx, id)
            val tpl = android.app.PendingIntent.getActivity(ctx, id,
                Intent(ctx, MainActivity::class.java).setAction("app.paper.LAUNCH").putExtra("act", "OPEN").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or WidgetIntents.mutableFlag())
            collection(ctx, mgr, id, ListWidgetService::class.java, if (cfg.source == "PINNED") "ЗАКРЕПЛЁННЫЕ" else "ПОСЛЕДНИЕ ЗАМЕТКИ",
                "Нет заметок", tpl, WidgetIntents.launch(ctx, "DASH"))
        }
    }
}

class TasksWidgetProvider : AppWidgetProvider() {
    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_TOGGLE) {
            val bid = intent.getStringExtra("blockId") ?: return
            async { app(ctx).notes.toggleTask(bid) }
        }
    }
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = async { ids.forEach { render(ctx, mgr, it) } }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, o: Bundle) = async { render(ctx, mgr, id) }
    override fun onDeleted(ctx: Context, ids: IntArray) = WidgetConfigStore.remove(ctx, ids)

    companion object {
        const val ACTION_TOGGLE = "app.paper.widget.TOGGLE"
        fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val tpl = android.app.PendingIntent.getBroadcast(ctx, id,
                Intent(ctx, TasksWidgetProvider::class.java).setAction(ACTION_TOGGLE),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or WidgetIntents.mutableFlag())
            collection(ctx, mgr, id, TasksWidgetService::class.java, "ЗАДАЧИ", "Нет задач. Добавьте чек-лист в заметку.", tpl, WidgetIntents.launch(ctx, "DASH"))
        }
    }
}

class ListWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(i: Intent): RemoteViewsFactory = Factory(applicationContext, i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))

    private class Factory(val ctx: Context, val wid: Int) : RemoteViewsFactory {
        var items: List<NoteEntity> = emptyList(); var cfg = WidgetConfig()
        override fun onCreate() {}
        override fun onDataSetChanged() {
            cfg = WidgetConfigStore.get(ctx, wid)
            val all = runBlocking { app(ctx).db.notes().observe("").first() }
            items = (if (cfg.source == "PINNED") all.filter { it.pinned } else all.sortedByDescending { it.updatedAt }).take(cfg.count)
        }
        override fun onDestroy() {}
        override fun getCount() = items.size
        override fun getViewAt(i: Int): RemoteViews {
            val n = items[i]; val col = WidgetStyle.colors(cfg)
            val rv = RemoteViews(ctx.packageName, R.layout.item_note)
            rv.setTextViewText(R.id.item_title, n.title.ifBlank { "Без названия" }); rv.setTextColor(R.id.item_title, col.text)
            rv.setTextViewText(R.id.item_body, n.preview.replace('\n', ' ')); rv.setTextColor(R.id.item_body, col.sub)
            rv.setOnClickFillInIntent(R.id.item_root, Intent().putExtra("noteId", n.id))
            return rv
        }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(i: Int) = items[i].id.hashCode().toLong()
        override fun hasStableIds() = true
    }
}

class TasksWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(i: Intent): RemoteViewsFactory = Factory(applicationContext, i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))

    private class Factory(val ctx: Context, val wid: Int) : RemoteViewsFactory {
        var items: List<TaskRow> = emptyList(); var cfg = WidgetConfig()
        override fun onCreate() {}
        override fun onDataSetChanged() {
            cfg = WidgetConfigStore.get(ctx, wid)
            items = runBlocking { app(ctx).db.blocks().tasks(cfg.count) }
        }
        override fun onDestroy() {}
        override fun getCount() = items.size
        override fun getViewAt(i: Int): RemoteViews {
            val t = items[i]; val col = WidgetStyle.colors(cfg)
            val rv = RemoteViews(ctx.packageName, R.layout.item_task)
            rv.setImageViewResource(R.id.task_check, if (t.checked) R.drawable.ic_w_check else R.drawable.ic_w_box)
            rv.setInt(R.id.task_check, "setColorFilter", col.text)
            val label = android.text.SpannableString(t.text)
            if (t.checked) label.setSpan(android.text.style.StrikethroughSpan(), 0, t.text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            rv.setTextViewText(R.id.task_text, label); rv.setTextColor(R.id.task_text, if (t.checked) col.sub else col.text)
            rv.setTextViewText(R.id.task_note, t.title.ifBlank { "Без названия" }); rv.setTextColor(R.id.task_note, col.sub)
            rv.setOnClickFillInIntent(R.id.item_root, Intent().putExtra("blockId", t.id))
            return rv
        }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(i: Int) = items[i].id.hashCode().toLong()
        override fun hasStableIds() = true
    }
}
