package app.paper.media

import android.content.Context
import app.paper.PaperApp
import app.paper.database.BlockEntity
import app.paper.editor.BT
import app.paper.editor.Money
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Расшифровка голосовых заметок прямо на телефоне (Vosk, русская модель лежит внутри приложения).
 * Интернет не нужен, звук никуда не отправляется. Записи обрабатываются по одной,
 * работа продолжается, даже если выйти из заметки.
 */
object Transcriber {
    private const val MODEL = "vosk-model-small-ru-0.22" // то же имя, что в app/build.gradle.kts

    sealed interface State {
        data object Waiting : State
        data class Working(val percent: Int) : State
        data class Failed(val message: String) : State
    }

    /** Состояние по id вложения. */
    val states = MutableStateFlow<Map<String, State>>(emptyMap())
    /** Растёт, когда появился готовый текст для открытой заметки. */
    val ready = MutableStateFlow(0)
    /** Заметка, открытая сейчас в редакторе: в неё текст вставляет сам редактор. */
    @Volatile var openNoteId: String? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val jobs = HashMap<String, Job>()
    private val turn = Mutex()
    @Volatile private var model: Model? = null

    fun start(context: Context, m: AttachMeta) {
        if (jobs[m.id]?.isActive == true) return
        val app = context.applicationContext as PaperApp
        set(m.id, State.Waiting)
        val job = scope.launch {
            try {
                val text = turn.withLock {
                    set(m.id, State.Working(0))
                    withContext(Dispatchers.Default) { recognize(app, m) }
                }
                if (text.isEmpty()) set(m.id, State.Failed("Речь не распознана"))
                else { deliver(app, m.noteId, m.id, text); set(m.id, null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                set(m.id, State.Failed("Не получилось: ${(e.message ?: e.javaClass.simpleName).take(120)}"))
            }
        }
        jobs[m.id] = job
        job.invokeOnCompletion {
            scope.launch {
                if (jobs[m.id] === job) {
                    jobs.remove(m.id)
                    if (job.isCancelled) set(m.id, null)
                }
                if (jobs.isEmpty()) { model?.close(); model = null } // модель занимает много памяти
            }
        }
    }

    fun cancel(attId: String) { jobs[attId]?.cancel(); set(attId, null) }

    /** Забирает готовый текст (абзацы), если он ещё не вставлен в заметку. */
    fun take(ctx: Context, noteId: String, attId: String): List<String>? {
        val f = textFile(ctx, noteId, attId)
        if (!f.exists()) return null
        val lines = f.readLines().filter { it.isNotBlank() }
        f.delete()
        return lines.ifEmpty { null }
    }

    private fun set(id: String, s: State?) = states.update { if (s == null) it - id else it + (id to s) }

    private fun textFile(ctx: Context, noteId: String, attId: String) = File(AttachmentStore.dir(ctx, noteId), "$attId.transcript")

    private suspend fun recognize(app: PaperApp, m: AttachMeta): List<String> {
        val context = currentCoroutineContext()
        val engine = model ?: Model(unpackModel(app).path).also { model = it }
        val phrases = ArrayList<String>()
        var rec: Recognizer? = null
        var upsampler: Upsampler? = null
        val chunk = ShortArray(8000)
        var filled = 0
        var shown = 0
        fun phrase(json: String) { val t = JSONObject(json).optString("text"); if (t.isNotBlank()) phrases.add(t) }
        fun feed() {
            val r = rec ?: return
            if (filled > 0 && r.acceptWaveForm(chunk, filled)) phrase(r.result)
            filled = 0
        }
        try {
            decodeAudio(AttachmentStore.file(app, m)) { samples, rate, timeUs ->
                context.ensureActive() // кнопка «Отмена»
                if (rec == null) {
                    if (rate < 16000) upsampler = Upsampler(rate, 16000)
                    rec = Recognizer(engine, maxOf(rate, 16000).toFloat())
                }
                val data = upsampler?.process(samples) ?: samples
                var off = 0
                while (off < data.size) {
                    val n = minOf(data.size - off, chunk.size - filled)
                    data.copyInto(chunk, filled, off, off + n)
                    filled += n; off += n
                    if (filled == chunk.size) feed()
                }
                if (m.durationMs > 0) {
                    val p = (timeUs / 10 / m.durationMs).toInt().coerceIn(0, 99)
                    if (p > shown) { shown = p; set(m.id, State.Working(p)) }
                }
            }
            feed()
            rec?.let { phrase(it.finalResult) }
        } finally {
            rec?.close()
        }
        return paragraphs(phrases)
    }

    /** Модель из assets один раз копируется в файлы приложения: распознаватель читает только с диска. */
    private fun unpackModel(ctx: Context): File {
        val dir = File(ctx.noBackupFilesDir, "vosk/$MODEL")
        val done = File(dir, ".ready")
        if (done.exists()) return dir
        if (ctx.assets.list(MODEL).isNullOrEmpty()) throw IOException("в приложении нет модели распознавания")
        dir.deleteRecursively()
        fun copy(path: String, to: File) {
            val children = ctx.assets.list(path).orEmpty()
            if (children.isEmpty()) ctx.assets.open(path).use { input -> to.outputStream().use { input.copyTo(it) } }
            else { to.mkdirs(); children.forEach { copy("$path/$it", File(to, it)) } }
        }
        dir.parentFile?.mkdirs()
        copy(MODEL, dir)
        done.writeText("ok")
        return dir
    }

    /**
     * Текст сначала пишется в файл рядом с записью, чтобы не пропасть. Открытую заметку дополняет
     * редактор, закрытую — сразу база (тогда текст тут же находится поиском).
     */
    private suspend fun deliver(app: PaperApp, noteId: String, attId: String, text: List<String>) {
        val file = textFile(app, noteId, attId)
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text.joinToString("\n"))
        tmp.renameTo(file)
        if (openNoteId != noteId && withContext(Dispatchers.IO) { appendToSaved(app, noteId, attId, text) }) file.delete()
        else ready.update { it + 1 }
    }

    private suspend fun appendToSaved(app: PaperApp, noteId: String, attId: String, text: List<String>): Boolean {
        val (note, rows) = app.notes.load(noteId)
        if (note == null) return false
        val i = rows.indexOfFirst { it.type == BT.AUDIO && it.attachmentId == attId }
        if (i < 0) return false
        var j = i + 1
        while (j < rows.size && rows[j].type == BT.TIMENOTE) j++
        val blocks = rows.toMutableList()
        blocks.addAll(j, text.map { BlockEntity(UUID.randomUUID().toString(), noteId, 0, BT.PARAGRAPH, it) })
        val preview = blocks.mapNotNull { b ->
            when (b.type) {
                in BT.TEXT -> b.text.takeIf { it.isNotBlank() }
                BT.MONEY -> Money.line(b.text, false).takeIf { it.isNotBlank() }
                else -> null
            }
        }.take(5).joinToString("\n").take(280)
        app.notes.save(
            note.copy(preview = preview, searchText = (listOf(note.searchText) + text).filter { it.isNotBlank() }.joinToString("\n"), updatedAt = System.currentTimeMillis()),
            blocks.mapIndexed { n, b -> b.copy(position = n) }
        )
        return true
    }
}
