package app.paper.templates

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.database.BlockEntity
import app.paper.database.FolderEntity
import app.paper.database.NoteEntity
import app.paper.editor.BT
import app.paper.editor.Money
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class TBlock(val type: String, val text: String = "")

/**
 * Шаблон = заметка с готовыми блоками + папка (подпапки создаются сами).
 * start: что сделать сразу после открытия (GALLERY – выбрать скриншоты, LINK – добавить ссылку, MONEY – начать вводить суммы).
 */
data class Template(
    val key: String, val group: String, val title: String, val hint: String, val icon: ImageVector,
    val folder: List<String>, val noteTitle: String, val blocks: List<TBlock>, val start: String? = null,
    val tags: List<String> = emptyList(),
    /** true: шаблон открывает одну постоянную заметку (если она уже есть), а не создаёт новую */
    val persistent: Boolean = false
)

private fun h(t: String) = TBlock(BT.HEADING, t)
private fun p(t: String = "") = TBlock(BT.PARAGRAPH, t)
private fun c(t: String = "") = TBlock(BT.CHECK, t)
private fun m(name: String = "") = TBlock(BT.MONEY, Money.Row(name, "").encode())
private fun total() = TBlock(BT.TOTAL)

object Templates {
    private fun month(): String =
        SimpleDateFormat("LLLL yyyy", Locale.forLanguageTag("ru")).format(Date()).replaceFirstChar { it.uppercase() }

    private fun wish(key: String, what: String, icon: ImageVector) = Template(
        key, "Хочу (желаемое)", what, "Ссылки на товары сами сгруппируются по магазинам", icon,
        listOf("Покупки", "Желаемое", what), "Хочу: $what", listOf(h("Хочу: $what"), p()), start = "LINK", persistent = true
    )

    fun all(): List<Template> = listOf(
        Template("shop_must", "Покупки", "Продукты и обязательное", "Чек-лист: что нужно купить", Icons.Outlined.ShoppingCart,
            listOf("Покупки", "Обязательное"), "Продукты",
            listOf(h("Продукты"), c(), c(), c(), h("Дом и быт"), c(), c())),
        Template("shop_sum", "Покупки", "Покупки с суммами", "Цены в столбик и итог внизу", Icons.Outlined.Receipt,
            listOf("Покупки", "Обязательное"), "Покупки с суммами",
            listOf(h("Что купить"), m(), m(), m(), total()), start = "MONEY"),
        wish("wish_clothes", "Одежда", Icons.Outlined.Checkroom),
        wish("wish_vinyl", "Винил", Icons.Outlined.Album),
        wish("wish_books", "Книги", Icons.Outlined.MenuBook),
        wish("wish_tech", "Техника", Icons.Outlined.Devices),
        wish("wish_home", "Для дома", Icons.Outlined.Home),
        wish("wish_other", "Другое", Icons.Outlined.Favorite),
        Template("to_read", "Читать и смотреть", "Что почитать", "Список книг, которые хочется прочитать", Icons.Outlined.MenuBook,
            listOf("Книги и фильмы", "Что почитать"), "Что почитать", listOf(h("Что почитать"), c(), c(), c()), persistent = true),
        Template("to_watch", "Читать и смотреть", "Что посмотреть", "Список фильмов и сериалов", Icons.Outlined.Movie,
            listOf("Книги и фильмы", "Что посмотреть"), "Что посмотреть", listOf(h("Что посмотреть"), c(), c(), c()), persistent = true),
        Template("fl_track", "Музыка", "Трек в FL Studio", "Темп, тональность, жанр, синты, эффекты, чек-лист и структура", Icons.Outlined.Tune,
            listOf("Музыка", "Треки"), "Новый трек", emptyList()),
        Template("score", "Музыка", "Личная партитура", "Секреты Геса: ноты, схемы, слова, ссылки, числа компрессии", Icons.Outlined.MusicNote,
            emptyList(), "Партитура", emptyList()),
        Template("shazam", "Музыка", "Шазам", "Скриншоты найденных треков", Icons.Outlined.MusicNote,
            listOf("Музыка", "Шазам"), "Шазам", listOf(h("Шазам"), p()), start = "GALLERY"),
        Template("spotify", "Музыка", "Спотифай", "Скриншоты и ссылки из Spotify", Icons.Outlined.Headphones,
            listOf("Музыка", "Спотифай"), "Спотифай", listOf(h("Спотифай"), p()), start = "GALLERY"),
        Template("bills", "Финансы", "Счета и платежи", "Аренда, связь, коммуналка: итог и что уже оплачено", Icons.Outlined.Payments,
            listOf("Финансы", "Счета"), "Счета: ${month()}",
            listOf(h("Счета"), m("Аренда"), m("Интернет"), m("Телефон"), m("Коммуналка"), total()), start = "MONEY"),
        Template("budget", "Финансы", "Бюджет месяца", "Доходы и расходы с итогом по каждому разделу", Icons.Outlined.AccountBalanceWallet,
            listOf("Финансы", "Бюджет"), "Бюджет: ${month()}",
            listOf(h("Доходы"), m("Зарплата"), m(), total(), h("Расходы"), m("Еда"), m("Транспорт"), m(), total()), start = "MONEY"),
        Template("calc", "Финансы", "Калькулятор", "Вписали 10к, ниже ещё 10к, внизу итог", Icons.Outlined.Calculate,
            listOf("Финансы", "Калькулятор"), "Расчёт",
            listOf(h("Калькулятор"), p("Суммы можно писать так: 10к, 2 500, 1,5к."), m(), m(), m(), total()), start = "MONEY"),
    )

    /** Находит или создаёт цепочку папок: ["Покупки", "Желаемое", "Винил"]. Возвращает id последней. */
    suspend fun ensureFolder(app: PaperApp, path: List<String>): String? {
        var parent: String? = null
        for (name in path) {
            val found = app.db.org().folders().firstOrNull { it.name == name && it.parentId == parent }
            val f = found ?: FolderEntity(UUID.randomUUID().toString(), name, parent, null, false, System.currentTimeMillis())
            if (found == null) app.notes.saveFolder(f)
            parent = f.id
        }
        return parent
    }

    suspend fun create(app: PaperApp, t: Template): String {
        val folderId = ensureFolder(app, t.folder)
        if (t.persistent && folderId != null) {
            val list = app.db.notes().inFolder(folderId)
            val old = list.firstOrNull { it.title == t.noteTitle } ?: list.firstOrNull()
            if (old != null) {
                if (old.archived) app.db.notes().setArchived(old.id, false)
                return old.id
            }
        }
        val now = System.currentTimeMillis()
        val nid = UUID.randomUUID().toString()
        val src = t.blocks.toMutableList()
        if (src.lastOrNull()?.type != BT.PARAGRAPH) src.add(p())
        val blocks = src.mapIndexed { i, b -> BlockEntity(UUID.randomUUID().toString(), nid, i, b.type, b.text, "[]", null, false) }
        val texts = blocks.filter { it.type in BT.TEXT && it.text.isNotBlank() }.map { it.text }
        val note = NoteEntity(
            id = nid, title = t.noteTitle, preview = texts.take(5).joinToString("\n").take(280), searchText = texts.joinToString("\n"),
            folderId = folderId, hasChecklist = blocks.any { it.type == BT.CHECK }, createdAt = now, updatedAt = now
        )
        app.notes.save(note, blocks)
        t.tags.forEach { runCatching { app.notes.addTag(nid, it) } }
        return nid
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesSheet(onPick: (Template) -> Unit, onDismiss: () -> Unit) {
    val groups = remember { Templates.all().groupBy { it.group } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item { Text("Шаблоны", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp)) }
            item {
                Text("Заметка создаётся сразу в нужной папке. Вложения, голосовые и ссылки работают как в обычных заметках.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.forEach { (g, list) ->
                item(key = "g_$g") { Text(g, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)) }
                items(list, key = { it.key }) { t ->
                    ListItem(
                        headlineContent = { Text(t.title) }, supportingContent = { Text(t.hint) },
                        leadingContent = { Icon(t.icon, null) },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.clickable { onPick(t) }
                    )
                }
            }
        }
    }
}
