package app.paper.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.*
import android.text.style.*
import app.paper.PaperApp
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.draw.DrawingStore
import app.paper.editor.BT
import app.paper.editor.LinkData
import app.paper.editor.Span
import app.paper.editor.SpanJson
import app.paper.media.AttachmentStore
import app.paper.media.ImageLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Doc(val note: NoteEntity, val blocks: List<BlockEntity>)

object Exporter {
    suspend fun load(ctx: Context, noteId: String): Doc? {
        val app = ctx.applicationContext as PaperApp
        val (n, b) = app.notes.load(noteId); return n?.let { Doc(it, b) }
    }

    private fun attFile(ctx: Context, d: Doc, b: BlockEntity): File? {
        val id = b.attachmentId ?: return null
        return if (b.type == BT.DRAWING) DrawingStore.pngFile(ctx, d.note.id, id)
        else AttachmentStore.readMeta(ctx, d.note.id, id)?.let { AttachmentStore.file(ctx, it) }
    }

    private fun segments(text: String, spans: List<Span>): List<Pair<String, Set<Char>>> {
        val cuts = (spans.flatMap { listOf(it.s, it.e) } + 0 + text.length).filter { it in 0..text.length }.distinct().sorted()
        return cuts.zipWithNext().map { (a, b) -> text.substring(a, b) to spans.filter { it.s <= a && it.e >= b }.map { it.t }.toSet() }.filter { it.first.isNotEmpty() }
    }
    private fun title(d: Doc) = d.note.title.ifBlank { "Без названия" }
    private fun header(d: Doc) = DateFormat.getDateTimeInstance().format(Date(d.note.updatedAt))

    fun toText(d: Doc): String = buildString {
        appendLine(title(d)); appendLine(header(d)); appendLine()
        var n = 0
        d.blocks.forEach { b ->
            if (b.type == BT.NUMBER) n++ else n = 0
            when (b.type) {
                BT.BULLET -> appendLine("• ${b.text}"); BT.NUMBER -> appendLine("$n. ${b.text}")
                BT.CHECK -> appendLine((if (b.checked) "[x] " else "[ ] ") + b.text); BT.QUOTE -> appendLine("> ${b.text}")
                BT.DIVIDER -> appendLine("-----"); BT.DRAWING -> appendLine("[рисунок]")
                BT.LINK -> appendLine(LinkData.parse(b.text).let { if (it.title.isBlank()) it.url else "${it.title}: ${it.url}" })
                BT.IMAGE, BT.VIDEO, BT.AUDIO, BT.FILE -> appendLine("[${b.type.lowercase()}: ${b.text}]")
                else -> appendLine(b.text)
            }
        }
    }

    fun toMarkdown(ctx: Context, d: Doc): String = buildString {
        appendLine("# ${title(d)}"); appendLine(); appendLine("_${header(d)}_"); appendLine()
        var n = 0
        d.blocks.forEach { b ->
            if (b.type == BT.NUMBER) n++ else n = 0
            val styled = segments(b.text, SpanJson.decode(b.spansJson)).joinToString("") { (t, st) ->
                var s = t
                if ('B' in st) s = "**$s**"; if ('I' in st) s = "*$s*"; if ('S' in st) s = "~~$s~~"; if ('U' in st) s = "<u>$s</u>"; s
            }
            val file = attFile(ctx, d, b)?.name
            when (b.type) {
                BT.HEADING -> appendLine("## $styled"); BT.BULLET -> appendLine("- $styled"); BT.NUMBER -> appendLine("$n. $styled")
                BT.CHECK -> appendLine("- [${if (b.checked) "x" else " "}] $styled"); BT.QUOTE -> appendLine("> $styled")
                BT.DIVIDER -> appendLine("---")
                BT.LINK -> appendLine(LinkData.parse(b.text).let { "[${it.label}](${it.url})" })
                BT.IMAGE, BT.DRAWING -> appendLine("![${b.text}](attachments/$file)")
                BT.VIDEO, BT.AUDIO, BT.FILE -> appendLine("[${b.text.ifBlank { file ?: "файл" }}](attachments/$file)")
                else -> appendLine(styled)
            }
            appendLine()
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun toHtml(ctx: Context, d: Doc): String = buildString {
        append("<!doctype html><html><head><meta charset=\"utf-8\"><title>${esc(title(d))}</title><style>body{font-family:Georgia,serif;max-width:720px;margin:2em auto;padding:0 1em;line-height:1.6;color:#211c16;background:#f7f4ee}img,video{max-width:100%}blockquote{border-left:3px solid #999;margin-left:0;padding-left:1em;color:#555}</style></head><body>")
        append("<h1>${esc(title(d))}</h1><p><small>${esc(header(d))}</small></p>")
        var open = ""
        fun close() { if (open.isNotEmpty()) { append("</$open>"); open = "" } }
        d.blocks.forEach { b ->
            val want = when (b.type) { BT.BULLET, BT.CHECK -> "ul"; BT.NUMBER -> "ol"; else -> "" }
            if (want != open) { close(); if (want.isNotEmpty()) { append("<$want>"); open = want } }
            val styled = segments(b.text, SpanJson.decode(b.spansJson)).joinToString("") { (t, st) ->
                var s = esc(t); if ('B' in st) s = "<b>$s</b>"; if ('I' in st) s = "<i>$s</i>"; if ('U' in st) s = "<u>$s</u>"; if ('S' in st) s = "<s>$s</s>"; s
            }
            val file = attFile(ctx, d, b)?.name
            when (b.type) {
                BT.HEADING -> append("<h2>$styled</h2>"); BT.BULLET, BT.NUMBER -> append("<li>$styled</li>")
                BT.CHECK -> append("<li>${if (b.checked) "&#9745;" else "&#9744;"} $styled</li>"); BT.QUOTE -> append("<blockquote>$styled</blockquote>")
                BT.DIVIDER -> append("<hr>")
                BT.LINK -> append(LinkData.parse(b.text).let { "<p><a href=\"${esc(it.url)}\" style=\"display:inline-block;padding:.5em 1em;border-radius:1.5em;background:#e6ecf5;text-decoration:none;color:#1f2d44\">&#127760; ${esc(it.label)}</a></p>" })
                BT.IMAGE, BT.DRAWING -> append("<figure><img src=\"attachments/$file\" alt=\"\"><figcaption>${esc(b.text)}</figcaption></figure>")
                BT.VIDEO -> append("<video controls src=\"attachments/$file\"></video><p>${esc(b.text)}</p>")
                BT.AUDIO -> append("<audio controls src=\"attachments/$file\"></audio><p>${esc(b.text)}</p>")
                BT.FILE -> append("<p><a href=\"attachments/$file\">${esc(b.text.ifBlank { file ?: "файл" })}</a></p>")
                else -> append("<p>$styled</p>")
            }
        }
        close(); append("</body></html>")
    }

    fun toJson(d: Doc): String {
        val n = d.note
        val note = JSONObject().put("title", n.title).put("createdAt", n.createdAt).put("updatedAt", n.updatedAt)
            .put("backgroundId", n.backgroundId ?: JSONObject.NULL).put("style", n.styleJson ?: JSONObject.NULL)
        val arr = JSONArray()
        d.blocks.forEach { arr.put(JSONObject().put("type", it.type).put("text", it.text).put("spans", it.spansJson).put("checked", it.checked).put("attachmentId", it.attachmentId ?: JSONObject.NULL)) }
        return JSONObject().put("format", "paper-note-1").put("note", note).put("blocks", arr).toString(2)
    }

    /** Note as Markdown + JSON + all its attachments in one ZIP. */
    fun writeZip(ctx: Context, d: Doc, out: OutputStream) {
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("note.md")); z.write(toMarkdown(ctx, Doc(d.note, app.paper.editor.Money.flatten(d.blocks))).toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("note.json")); z.write(toJson(d).toByteArray()); z.closeEntry()
            d.blocks.mapNotNull { attFile(ctx, d, it) }.distinct().filter { it.exists() }.forEach { f ->
                z.putNextEntry(ZipEntry("attachments/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
    }

    fun writePdf(ctx: Context, d: Doc, out: OutputStream) {
        val pw = 595; val ph = 842; val m = 44; val cw = pw - 2 * m
        val pdf = PdfDocument(); var page = pdf.startPage(PdfDocument.PageInfo.Builder(pw, ph, 1).create()); var c: Canvas = page.canvas; var y = m.toFloat(); var no = 1
        fun newPage() { pdf.finishPage(page); no++; page = pdf.startPage(PdfDocument.PageInfo.Builder(pw, ph, no).create()); c = page.canvas; y = m.toFloat() }
        fun text(s: CharSequence, size: Float, gap: Float = 6f) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = Color.rgb(33, 28, 22); typeface = android.graphics.Typeface.SERIF }
            val l = StaticLayout.Builder.obtain(s, 0, s.length, tp, cw).setLineSpacing(0f, 1.2f).build()
            for (i in 0 until l.lineCount) {
                val top = l.getLineTop(i); val bot = l.getLineBottom(i)
                if (y + (bot - top) > ph - m) newPage()
                c.save(); c.translate(m.toFloat(), y - top); c.clipRect(0, top, cw, bot); l.draw(c); c.restore(); y += (bot - top)
            }
            y += gap
        }
        text(SpannableString(title(d)).apply { setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, length, 0) }, 24f, 2f)
        text(header(d), 10f, 12f)
        var n = 0
        d.blocks.forEach { b ->
            if (b.type == BT.NUMBER) n++ else n = 0
            val prefix = when (b.type) { BT.BULLET -> "• "; BT.NUMBER -> "$n. "; BT.CHECK -> if (b.checked) "[x] " else "[ ] "; BT.QUOTE -> "“"; else -> "" }
            when (b.type) {
                BT.DIVIDER -> { if (y + 12 > ph - m) newPage(); c.drawLine(m.toFloat(), y + 4, (pw - m).toFloat(), y + 4, Paint().apply { color = Color.GRAY }); y += 14 }
                BT.IMAGE, BT.DRAWING -> {
                    val bmp = attFile(ctx, d, b)?.let { ImageLoader.decode(it, 1200) }
                    if (bmp != null) {
                        val h = bmp.height * (cw.toFloat() / bmp.width)
                        if (y + h > ph - m) newPage()
                        c.drawBitmap(bmp, null, android.graphics.RectF(m.toFloat(), y, (m + cw).toFloat(), y + h), Paint(Paint.FILTER_BITMAP_FLAG)); y += h + 6
                        if (b.text.isNotBlank()) text(b.text, 10f)
                    }
                }
                BT.LINK -> text(LinkData.parse(b.text).let { if (it.title.isBlank()) it.url else "${it.title} - ${it.url}" }, 12f)
                BT.VIDEO, BT.AUDIO, BT.FILE -> text("[${b.type.lowercase()}] ${b.text}", 12f)
                else -> {
                    val sb = SpannableStringBuilder(prefix + b.text); val o = prefix.length
                    SpanJson.decode(b.spansJson).forEach { s ->
                        val a = s.s + o; val e = (s.e + o).coerceAtMost(sb.length); if (e > a) sb.setSpan(when (s.t) {
                            'B' -> StyleSpan(android.graphics.Typeface.BOLD); 'I' -> StyleSpan(android.graphics.Typeface.ITALIC)
                            'U' -> UnderlineSpan(); else -> StrikethroughSpan() }, a, e, 0)
                    }
                    if (b.type == BT.HEADING) { sb.setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, sb.length, 0); text(sb, 18f) } else text(sb, 12f)
                }
            }
        }
        pdf.finishPage(page); pdf.writeTo(out); pdf.close()
    }

    /** kind: TXT, MD, HTML, PDF, JSON, ZIP */
    fun write(ctx: Context, d: Doc, kind: String, out: OutputStream) {
        val flat = Doc(d.note, app.paper.editor.Money.flatten(d.blocks)) // суммы и «Итого» становятся обычными строками
        when (kind) {
            "TXT" -> out.write(toText(flat).toByteArray()); "MD" -> out.write(toMarkdown(ctx, flat).toByteArray())
            "HTML" -> out.write(toHtml(ctx, flat).toByteArray()); "JSON" -> out.write(toJson(d).toByteArray())
            "PDF" -> writePdf(ctx, flat, out); "ZIP" -> writeZip(ctx, d, out)
        }
    }
    fun ext(kind: String) = kind.lowercase()
}
