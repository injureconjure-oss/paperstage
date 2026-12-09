package app.paper.editor

import kotlinx.coroutines.flow.MutableSharedFlow

/** Мысль с таймкодом под аудиозаписью: текст блока «миллисекунды\nтекст». */
object TimeNote {
    fun encode(ms: Long, text: String) = "$ms\n$text"
    fun parse(s: String): Pair<Long, String> {
        val i = s.indexOf('\n')
        return if (i < 0) (s.toLongOrNull() ?: 0L) to "" else (s.substring(0, i).toLongOrNull() ?: 0L) to s.substring(i + 1)
    }
}

/** Тап по таймкоду мысли просит плеер нужной записи перемотать: (id блока аудио, миллисекунды). */
object PlayerBus {
    val seek = MutableSharedFlow<Pair<String, Long>>(extraBufferCapacity = 4)
}
