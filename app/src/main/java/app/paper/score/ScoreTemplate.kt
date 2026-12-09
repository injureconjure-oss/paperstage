package app.paper.score

import app.paper.PaperApp
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.editor.BT
import app.paper.editor.NoteStyle
import app.paper.editor.NoteStyleJson
import app.paper.editor.Staff
import app.paper.editor.StaffJson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * «Личная партитура» по интервью Гесаффелштайна: каждую идею записываем в заметку, схемы, слова, ссылки, числа компрессии.
 * Понятна только автору, потом всё переносится в машины. Это обычная заметка (kind = "score") с блоками-станами.
 */
object ScoreTemplate {
    private data class T(val type: String, val text: String = "")

    suspend fun create(app: PaperApp): String {
        val now = System.currentTimeMillis()
        val nid = UUID.randomUUID().toString()
        val day = SimpleDateFormat("d MMMM", Locale.forLanguageTag("ru")).format(Date(now))
        val treble = StaffJson.encode(Staff(clef = "G", open = false))
        val bass = StaffJson.encode(Staff(clef = "F", open = false))
        val src = listOf(
            T(BT.HEADING, "Идея"), T(BT.PARAGRAPH),
            T(BT.STAFF, treble),
            T(BT.HEADING, "Схема"), T(BT.PARAGRAPH, "Интро → развитие → дроп → брейк → финал. Стрелки, блоки, как понятно только мне."),
            T(BT.HEADING, "Слова"), T(BT.PARAGRAPH),
            T(BT.STAFF, bass),
            T(BT.HEADING, "Ссылки"), T(BT.PARAGRAPH),
            T(BT.HEADING, "Числа"), T(BT.PARAGRAPH, "Темп ___ · компрессия: ratio ___ / attack ___ / release ___ / threshold ___"),
            T(BT.HEADING, "В машины"),
            T(BT.CHECK, "Перенести в FL Studio"), T(BT.CHECK, "Синты и патчи"), T(BT.CHECK, "Компрессия и сведение"),
            T(BT.PARAGRAPH),
        )
        val blocks = src.mapIndexed { i, b -> BlockEntity(UUID.randomUUID().toString(), nid, i, b.type, b.text, "[]", null, false) }
        val texts = blocks.filter { it.type in BT.TEXT && it.text.isNotBlank() }.map { it.text }
        val note = NoteEntity(
            id = nid, title = "Партитура · $day", preview = texts.take(5).joinToString("\n").take(280), searchText = texts.joinToString("\n"),
            backgroundId = ScoreSettings.bgId(app), styleJson = NoteStyleJson.encode(NoteStyle(font = "mono", size = 16f, dim = ScoreSettings.dim(app), panel = ScoreSettings.panel(app))),
            hasChecklist = true, openTasks = 3, createdAt = now, updatedAt = now, kind = "score"
        )
        app.notes.save(note, blocks)
        return nid
    }
}
