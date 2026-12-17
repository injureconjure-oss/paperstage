package app.paper.media

/** Чистые функции расшифровки (без Android): сведение в моно, передискретизация и сборка текста. */

/** Каналы идут вперемешку (LRLR…); берётся среднее по каждому отсчёту. */
fun toMono(samples: ShortArray, channels: Int): ShortArray {
    if (channels <= 1) return samples
    return ShortArray(samples.size / channels) { i ->
        var sum = 0
        for (c in 0 until channels) sum += samples[i * channels + c]
        (sum / channels).toShort()
    }
}

/**
 * Линейное повышение частоты кусками (нужно только для записей ниже 16 кГц, например AMR):
 * распознаватель умеет понижать частоту сам, а повышать не умеет.
 */
class Upsampler(private val from: Int, private val to: Int) {
    private var prev: Short = 0
    private var started = false
    /** Позиция следующего выходного отсчёта в единицах 1/to входного шага, считая от prev. */
    private var pos = 0L

    fun process(input: ShortArray): ShortArray {
        if (input.isEmpty()) return input
        var start = 0
        if (!started) { prev = input[0]; started = true; start = 1 }
        val out = ShortArray(((input.size - start).toLong() * to / from + 2).toInt())
        var n = 0
        for (i in start until input.size) {
            val next = input[i]
            while (pos < to) {
                out[n++] = (prev + (next - prev) * pos / to).toInt().toShort()
                pos += from
            }
            pos -= to
            prev = next
        }
        return out.copyOf(n)
    }
}

/**
 * Фразы, разделённые паузами, превращаются в предложения (с большой буквы и с точкой),
 * а предложения собираются в абзацы примерно по [limit] знаков. Переносов строк внутри абзаца нет.
 */
fun paragraphs(phrases: List<String>, limit: Int = 350): List<String> {
    val result = ArrayList<String>()
    val cur = StringBuilder()
    for (raw in phrases) {
        val t = raw.replace(Regex("\\s+"), " ").trim()
        if (t.isEmpty()) continue
        if (cur.isNotEmpty()) cur.append(' ')
        cur.append(t.replaceFirstChar { it.uppercaseChar() })
        if (t.last() !in ".!?…") cur.append('.')
        if (cur.length >= limit) { result.add(cur.toString()); cur.clear() }
    }
    if (cur.isNotEmpty()) result.add(cur.toString())
    return result
}
