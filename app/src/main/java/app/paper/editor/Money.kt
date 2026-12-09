package app.paper.editor

import app.paper.database.BlockEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Строка суммы (MONEY) хранится в тексте блока как «название\nсумма»: база данных не меняется.
 * Блок TOTAL считает сумму всех MONEY-строк выше него до предыдущего TOTAL.
 */
object Money {
    data class Row(val name: String, val amount: String) {
        fun encode() = name.replace("\n", " ") + "\n" + amount.replace("\n", " ")
    }

    data class Item(val type: String, val text: String, val checked: Boolean)
    data class Total(val all: Double, val open: Double, val paid: Double, val lines: Int, val anyPaid: Boolean)

    fun parse(text: String): Row {
        val i = text.indexOf('\n')
        return if (i < 0) Row(text, "") else Row(text.substring(0, i), text.substring(i + 1))
    }

    /** "10к", "1,5к", "2 500", "100*3+50", "-300" -> число; null, если это не сумма. */
    fun value(raw: String): Double? {
        val f = raw.lowercase().replace(',', '.').replace('−', '-').replace('×', '*').replace('÷', '/')
            .filter { it in "0123456789.+-*/кkмm" }
        if (f.isEmpty()) return null
        val p = Parser(f)
        val v = p.expr()
        return if (v != null && p.pos == f.length && !v.isNaN() && !v.isInfinite()) v else null
    }

    private class Parser(val s: String) {
        var pos = 0
        private fun peek(): Char = if (pos < s.length) s[pos] else ' '

        fun expr(): Double? {
            var v = term() ?: return null
            while (peek() == '+' || peek() == '-') {
                val op = s[pos++]
                val r = term() ?: return null
                v = if (op == '+') v + r else v - r
            }
            return v
        }

        private fun term(): Double? {
            var v = factor() ?: return null
            while (peek() == '*' || peek() == '/') {
                val op = s[pos++]
                val r = factor() ?: return null
                if (op == '*') v *= r else { if (r == 0.0) return null; v /= r }
            }
            return v
        }

        private fun factor(): Double? {
            if (peek() == '-') { pos++; val r = factor() ?: return null; return -r }
            if (peek() == '+') { pos++; return factor() }
            val st = pos
            while (peek().isDigit() || peek() == '.') pos++
            if (st == pos) return null
            var n = s.substring(st, pos).toDoubleOrNull() ?: return null
            val c = peek()
            if (c == 'к' || c == 'k') { n *= 1000.0; pos++ }
            else if (c == 'м' || c == 'm') { n *= 1_000_000.0; pos++ }
            return n
        }
    }

    /** 12 345 или 12 345,50 (неразрывные пробелы). */
    fun format(v: Double): String {
        val a = abs(v)
        val s = if (abs(a - a.roundToLong()) < 0.005) String.format(Locale.US, "%,d", a.roundToLong())
                else String.format(Locale.US, "%,.2f", a)
        val r = s.replace(',', '\u00A0').replace('.', ',')
        return if (v < 0 && a >= 0.005) "−$r" else r
    }

    /** Для каждого блока TOTAL: сумма MONEY-строк с предыдущего TOTAL. Для остальных блоков null. */
    fun totals(items: List<Item>): List<Total?> {
        val out = ArrayList<Total?>(items.size)
        var start = 0
        for (i in items.indices) {
            if (items[i].type == BT.TOTAL) {
                var all = 0.0; var paid = 0.0; var n = 0; var anyPaid = false
                for (j in start until i) {
                    val m = items[j]
                    if (m.type != BT.MONEY) continue
                    val v = value(parse(m.text).amount) ?: continue
                    all += v; n++
                    if (m.checked) { paid += v; anyPaid = true }
                }
                out.add(Total(all, all - paid, paid, n, anyPaid))
                start = i + 1
            } else out.add(null)
        }
        return out
    }

    fun line(text: String, checked: Boolean): String {
        val r = parse(text)
        val v = value(r.amount)
        val a = if (v != null) format(v) else r.amount
        return (if (checked) "[x] " else "") + listOf(r.name, a).filter { it.isNotBlank() }.joinToString(" — ")
    }

    fun totalLine(t: Total?): String =
        "Итого: " + format(t?.all ?: 0.0) + if (t != null && t.anyPaid) " (оплачено ${format(t.paid)}, осталось ${format(t.open)})" else ""

    /** Для экспорта в текст, Markdown, HTML и PDF: суммы превращаются в обычные строки списка. */
    fun flatten(blocks: List<BlockEntity>): List<BlockEntity> {
        val tot = totals(blocks.map { Item(it.type, it.text, it.checked) })
        return blocks.mapIndexed { i, b ->
            when (b.type) {
                BT.MONEY -> b.copy(type = if (b.checked) BT.CHECK else BT.BULLET, text = line(b.text, false), spansJson = "[]")
                BT.TOTAL -> b.copy(type = BT.HEADING, text = totalLine(tot[i]), spansJson = "[]")
                BT.STAFF -> b.copy(type = BT.QUOTE, text = StaffText.describe(b.text), spansJson = "[]")
                BT.TIMENOTE -> TimeNote.parse(b.text).let { (ms, t) -> b.copy(type = BT.QUOTE, text = "${app.paper.media.fmtTime(ms)} — $t", spansJson = "[]") }
                else -> b
            }
        }
    }
}
