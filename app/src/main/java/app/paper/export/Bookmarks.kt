package app.paper.export

import app.paper.PaperApp
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.editor.BT
import app.paper.editor.LinkData
import app.paper.templates.Templates
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Импорт и экспорт закладок браузера (файл bookmarks.html: Chrome, Edge, Firefox, Safari, Opera). */
object Bookmarks {
    data class Mark(val path: List<String>, val title: String, val url: String)

    private val tok = Regex("<h3[^>]*>(.*?)</h3>|<dl[^>]*>|</dl>|<a\\s[^>]*?href\\s*=\\s*\"([^\"]*)\"[^>]*>(.*?)</a>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val tags = Regex("<[^>]+>")

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&#x27;", "'").replace("&amp;", "&")
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun parse(html: String): List<Mark> {
        val out = ArrayList<Mark>()
        val stack = ArrayList<String>()
        var pending: String? = null
        for (m in tok.findAll(html)) {
            val v = m.value.lowercase()
            when {
                v.startsWith("<h3") -> pending = unescape(tags.replace(m.groupValues[1], "")).trim()
                v.startsWith("<dl") -> { stack.add(pending ?: ""); pending = null }
                v.startsWith("</dl") -> if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
                else -> {
                    val url = unescape(m.groupValues[2]).trim()
                    if (url.startsWith("http", ignoreCase = true) || url.startsWith("ftp", ignoreCase = true)) {
                        val title = unescape(tags.replace(m.groupValues[3], "")).trim()
                        out.add(Mark(stack.filter { it.isNotEmpty() }, title, url))
                    }
                }
            }
        }
        return out
    }

    /** По одной заметке на каждую папку верхнего уровня; вложенные папки становятся заголовками. Возвращает (заметок, закладок). */
    suspend fun import(app: PaperApp, html: String): Pair<Int, Int> {
        val marks = parse(html)
        if (marks.isEmpty()) return 0 to 0
        val folderId = Templates.ensureFolder(app, listOf("Закладки"))!!
        val existing = app.db.notes().inFolder(folderId).map { it.title }.toSet()
        val stamp = SimpleDateFormat("d MMM HH:mm", Locale.forLanguageTag("ru")).format(Date())
        var notes = 0
        for ((top, group) in marks.groupBy { it.path.firstOrNull() ?: "Без папки" }) {
            val now = System.currentTimeMillis()
            val nid = UUID.randomUUID().toString()
            val title = if (top in existing) "$top ($stamp)" else top
            val blocks = ArrayList<BlockEntity>()
            fun add(type: String, t: String) { blocks.add(BlockEntity(UUID.randomUUID().toString(), nid, blocks.size, type, t, "[]", null, false)) }
            var lastSub = ""
            for (mk in group) {
                val sub = mk.path.drop(1).joinToString(" › ")
                if (sub != lastSub && sub.isNotEmpty()) add(BT.HEADING, sub)
                lastSub = sub
                add(BT.LINK, LinkData(mk.title.take(120), mk.url).encode())
            }
            add(BT.PARAGRAPH, "")
            val note = NoteEntity(id = nid, title = title, preview = "Закладок: ${group.size}",
                searchText = blocks.filter { it.type == BT.LINK }.joinToString("\n") { it.text.replace('\n', ' ') },
                folderId = folderId, createdAt = now, updatedAt = now)
            app.notes.save(note, blocks)
            notes++
        }
        return notes to marks.size
    }

    /** Все ссылки из видимых заметок: папки и заметки становятся папками закладок. */
    suspend fun export(app: PaperApp): String {
        val rows = app.db.blocks().links()
        val folders = app.db.org().folders()
        fun fpath(id: String?): List<String> {
            val names = ArrayList<String>(); var cur = id; var guard = 0
            while (cur != null && guard++ < 8) { val f = folders.firstOrNull { it.id == cur } ?: break; names.add(0, f.name); cur = f.parentId }
            return names
        }
        val items = rows.mapNotNull { r ->
            val d = LinkData.parse(r.text)
            if (d.url.isBlank()) null else (fpath(r.folderId) + r.title.ifBlank { "Без названия" }) to d
        }.sortedBy { it.first.joinToString("\u0001") }
        val sb = StringBuilder()
        sb.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        var cur = emptyList<String>()
        for ((path, d) in items) {
            var k = 0
            while (k < cur.size && k < path.size && cur[k] == path[k]) k++
            repeat(cur.size - k) { sb.append("</DL><p>\n") }
            for (i in k until path.size) sb.append("<DT><H3>").append(esc(path[i])).append("</H3>\n<DL><p>\n")
            cur = path
            sb.append("<DT><A HREF=\"").append(esc(d.url)).append("\">").append(esc(d.label)).append("</A>\n")
        }
        repeat(cur.size) { sb.append("</DL><p>\n") }
        sb.append("</DL><p>\n")
        return sb.toString()
    }
}
