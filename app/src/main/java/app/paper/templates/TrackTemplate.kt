package app.paper.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.paper.editor.BT

/** Группа меток. prefix добавляется к имени тега, чтобы теги разных групп не пересекались. */
class MarkerGroup(
    val key: String, val title: String, val items: List<String>,
    val single: Boolean = false, val prefix: String = ""
)

/** Метки для заметок о треках в FL Studio: из них собирается текст заметки и теги для поиска и фильтра. */
object TrackMarkers {
    private val roots = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    val groups: List<MarkerGroup> = listOf(
        MarkerGroup("genre", "Жанр", listOf(
            "Detroit techno", "Dark techno", "Acid techno", "Hard techno", "Minimal techno", "Industrial techno", "Dub techno", "Techno",
            "Italo disco", "Dark disco", "Italo dark", "Nu-disco", "Space disco", "Hi-NRG",
            "EBM", "Electro", "Dark electro", "Electroclash", "Industrial", "New wave", "Cold wave", "Minimal wave", "Synth-pop", "Post-punk",
            "Synthwave", "Darksynth", "Acid house", "Deep house", "Tech house", "Breakbeat"
        )),
        MarkerGroup("artist", "Стиль и референсы", listOf(
            "Gesaffelstein", "The Hacker", "Miss Kittin", "Vitalic", "Kraftwerk", "Front 242", "Nitzer Ebb",
            "Giorgio Moroder", "Boys Noize", "Perturbator", "Carpenter Brut", "Depeche Mode"
        )),
        MarkerGroup("mood", "Настроение", listOf(
            "Тёмное", "Холодное", "Агрессивное", "Гипнотическое", "Ночное", "Мрачное",
            "Танцевальное", "Меланхоличное", "Эпичное", "Минималистичное", "Ретро", "Футуристичное"
        )),
        MarkerGroup("type", "Тип", listOf("Оригинал", "Идея-петля", "Разбор трека", "Ремейк", "Ремикс", "Референс")),
        MarkerGroup("status", "Статус", listOf("Идея", "Набросок", "Аранжировка", "Сведение", "Мастеринг", "Готово"), single = true, prefix = "статус-"),
        MarkerGroup("key", "Тональность", roots.flatMap { listOf(it + "m", it) }, single = true, prefix = "key-"),
        MarkerGroup("parts", "Партии и звуки", listOf(
            "Кик", "Бас", "Acid-бас", "Арпеджио", "Лид", "Пэд", "Стэб", "Перкуссия", "Хэты", "Клэп и снейр", "Вокал", "Вокодер", "FX", "Шумы", "Атмосфера"
        )),
        MarkerGroup("arturia", "Синты Arturia", listOf(
            "Pigments", "Analog Lab V", "Mini V", "Modular V", "Jup-8 V", "Prophet-5 V", "CS-80 V", "OB-Xa V", "Matrix-12 V", "SEM V",
            "Synthi V", "Buchla Easel V", "DX7 V", "CZ V", "Synclavier V", "Emulator II V", "Solina V", "Mellotron V",
            "Farfisa V", "Vox Continental V", "Wurli V", "B-3 V", "Clavinet V", "Piano V", "Stage-73 V"
        )),
        MarkerGroup("fl", "Синты и инструменты FL Studio", listOf(
            "Sytrus", "Harmor", "Harmless", "3x Osc", "Toxic Biohazard", "Morphine", "Sakura", "Kepler", "Plucked!", "Transistor Bass",
            "Wasp", "Wasp XT", "Drumaxx", "FPC", "Fruity DX10", "BassDrum", "GMS", "Flex", "Sampler", "Slicex"
        )),
        MarkerGroup("gear", "Железо", listOf("Behringer K-2 MkII", "MIDI-клавиатура", "Arturia клавиатура")),
        MarkerGroup("fx", "Эффекты и плагины", listOf(
            "H-Delay", "Gross Beat", "Fruity Reeverb 2", "Fruity Delay 3", "Fruity Limiter", "Maximus", "Soundgoodizer", "Parametric EQ 2",
            "Fruity Waveshaper", "Fruity Fast Dist", "Fruity Blood Overdrive", "Fruity Chorus", "Fruity Phaser", "Fruity Flanger",
            "Vocodex", "Pitcher", "Emphasis", "Fruity Convolver", "Frequency Splitter", "Multiband Compressor", "Stereo Shaper", "Love Philter"
        )),
        MarkerGroup("tech", "Приёмы обработки", listOf(
            "Sidechain", "Saturation", "Distortion", "Bitcrush", "Parallel compression", "Reverb", "Delay",
            "Filter sweep", "Automation", "Resampling", "Vocoder", "Layering"
        ))
    )

    /** "Detroit techno" -> "detroit-techno", "C#m" -> "csm". */
    fun slug(s: String): String =
        s.lowercase().replace("#", "s").replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-')

    private val checklist = listOf(
        "Кик", "Бас", "Перкуссия и хэты", "Лид и арпеджио", "Пэды и атмосфера",
        "Вокал или вокодер", "FX и переходы", "Аранжировка", "Сведение", "Мастеринг", "Экспорт"
    )

    fun build(base: Template, title: String, bpmText: String, sel: Map<String, List<String>>, custom: String): Template {
        val name = title.trim().ifEmpty { "Новый трек" }
        val bpm = bpmText.toIntOrNull()?.takeIf { it in 40..300 }
        val key = sel["key"]?.firstOrNull()

        val tags = mutableListOf<String>()
        groups.forEach { g -> sel[g.key].orEmpty().forEach { tags += g.prefix + slug(it) } }
        if (bpm != null) { val lo = bpm / 10 * 10; tags += "bpm-$lo-${lo + 9}" }
        val own = custom.split(',', ';').map { it.trim().removePrefix("#").lowercase() }.filter { it.isNotEmpty() }
        tags += own

        val blocks = mutableListOf<TBlock>()
        blocks += TBlock(BT.HEADING, name)
        blocks += TBlock(BT.PARAGRAPH, "Темп: ${bpm ?: "___"} BPM · Тональность: ${key ?: "___"} · Размер: 4/4")
        groups.filter { it.key != "key" }.forEach { g ->
            val l = sel[g.key].orEmpty()
            if (l.isNotEmpty()) blocks += TBlock(BT.PARAGRAPH, "${g.title}: ${l.joinToString(", ")}")
        }
        if (own.isNotEmpty()) blocks += TBlock(BT.PARAGRAPH, "Свои метки: ${own.joinToString(", ")}")
        blocks += TBlock(BT.HEADING, "Чек-лист продакшна")
        checklist.forEach { blocks += TBlock(BT.CHECK, it) }
        blocks += TBlock(BT.HEADING, "Структура")
        listOf("Интро", "Развитие (build-up)", "Дроп", "Брейк", "Финал").forEach { blocks += TBlock(BT.PARAGRAPH, "$it — ") }
        blocks += TBlock(BT.HEADING, "Патчи и настройки")
        blocks += TBlock(BT.PARAGRAPH, "")
        blocks += TBlock(BT.HEADING, "Референсы")
        blocks += TBlock(BT.PARAGRAPH, "")
        blocks += TBlock(BT.HEADING, "Идеи")
        blocks += TBlock(BT.PARAGRAPH, "")

        return base.copy(noteTitle = name, blocks = blocks, tags = tags.distinct())
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackMarkersSheet(base: Template, onDone: (Template) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf("") }
    var bpm by remember { mutableStateOf("") }
    var custom by remember { mutableStateOf("") }
    val sel = remember { mutableStateMapOf<String, List<String>>() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Трек в FL Studio", style = MaterialTheme.typography.titleMedium)
            Text(
                "Отметь, что уже известно. Всё попадёт в заметку и в теги, по ним потом удобно искать и фильтровать. Остальное можно пропустить.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(title, { title = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                bpm, { bpm = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("Темп, BPM") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
            )
            TrackMarkers.groups.forEach { g ->
                Text(g.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    g.items.forEach { label ->
                        val cur = sel[g.key].orEmpty()
                        val on = label in cur
                        FilterChip(
                            selected = on,
                            onClick = { sel[g.key] = if (on) cur - label else if (g.single) listOf(label) else cur + label },
                            label = { Text(label) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(custom, { custom = it }, label = { Text("Свои теги через запятую") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { onDone(TrackMarkers.build(base, title, bpm, sel.toMap(), custom)) }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text("Создать заметку")
            }
        }
    }
}
