package app.paper.export

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.paper.PaperApp
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.editor.BT
import app.paper.editor.SpanJson
import org.json.JSONObject
import java.util.UUID

object Importer {
    /** Imports .txt/.md files (basic Markdown) and Paper note JSON. Returns the new note id. */
    suspend fun import(ctx: Context, uri: Uri): String? {
        val app = ctx.applicationContext as PaperApp
        var name = "Импорт"
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) ?: name }
        val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return null
        val now = System.currentTimeMillis(); val nid = UUID.randomUUID().toString()
        var title = name.substringBeforeLast('.')
        val blocks = ArrayList<BlockEntity>()
        fun add(type: String, t: String, checked: Boolean = false, spans: String = "[]", att: String? = null) {
            blocks.add(BlockEntity(UUID.randomUUID().toString(), nid, blocks.size, type, t, spans, att, checked))
        }
        if (name.endsWith(".json", true)) {
            val o = JSONObject(text); if (o.optString("format") != "paper-note-1") return null
            title = o.getJSONObject("note").optString("title", title)
            val a = o.getJSONArray("blocks")
            for (i in 0 until a.length()) {
                val b = a.getJSONObject(i); val type = b.getString("type")
                if (type in BT.TEXT || type == BT.DIVIDER || type == BT.LINK || type == BT.MONEY || type == BT.TOTAL || type == BT.TIMENOTE || type == BT.STAFF) add(type, b.getString("text"), b.optBoolean("checked"), b.optString("spans", "[]"))
            }
        } else {
            val num = Regex("^\\d+[.)]\\s+(.*)")
            text.lines().forEachIndexed { i, raw ->
                val l = raw.trimEnd()
                when {
                    l.isBlank() -> {}
                    l.startsWith("# ") && i == 0 -> title = l.removePrefix("# ")
                    l.startsWith("#") -> add(BT.HEADING, l.trimStart('#').trim())
                    l.startsWith("- [ ] ") -> add(BT.CHECK, l.removePrefix("- [ ] "))
                    l.startsWith("- [x] ", true) -> add(BT.CHECK, l.substring(6), true)
                    l.startsWith("- ") || l.startsWith("* ") -> add(BT.BULLET, l.substring(2))
                    num.matches(l) -> add(BT.NUMBER, num.find(l)!!.groupValues[1])
                    l.startsWith("> ") -> add(BT.QUOTE, l.removePrefix("> "))
                    l == "---" || l == "***" -> add(BT.DIVIDER, "")
                    else -> add(BT.PARAGRAPH, l)
                }
            }
        }
        if (blocks.isEmpty()) add(BT.PARAGRAPH, "")
        val texts = blocks.filter { it.type in BT.TEXT && it.text.isNotBlank() }.map { it.text }
        val note = NoteEntity(id = nid, title = title, preview = texts.take(5).joinToString("\n").take(280), searchText = texts.joinToString("\n"),
            hasChecklist = blocks.any { it.type == BT.CHECK }, openTasks = blocks.count { it.type == BT.CHECK && !it.checked },
            createdAt = now, updatedAt = now)
        app.notes.save(note, blocks)
        return nid
    }
}
