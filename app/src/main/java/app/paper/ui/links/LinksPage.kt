package app.paper.ui.links

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.database.LinkRow
import app.paper.editor.LinkData

/** Магазины и сервисы, которые узнаются по адресу ссылки. Остальные показываются по названию сайта. */
object Stores {
    private val rules = listOf(
        "aliexpress" to "AliExpress", "ali.ski" to "AliExpress", "pinduoduo" to "Pinduoduo", "yangkeduo" to "Pinduoduo",
        "ozon" to "Ozon", "wildberries" to "Wildberries", "wb.ru" to "Wildberries", "temu" to "Temu",
        "amazon" to "Amazon", "amzn" to "Amazon", "market.yandex" to "Яндекс Маркет", "kaspi" to "Kaspi",
        "lamoda" to "Lamoda", "ebay" to "eBay", "etsy" to "Etsy", "discogs" to "Discogs",
        "shazam" to "Shazam", "spotify" to "Spotify", "spoti.fi" to "Spotify", "music.yandex" to "Яндекс Музыка",
        "youtube" to "YouTube", "youtu.be" to "YouTube", "kinopoisk" to "Кинопоиск", "imdb" to "IMDb",
        "litres" to "Литрес", "labirint" to "Лабиринт", "goodreads" to "Goodreads", "t.me" to "Telegram"
    )
    private val shops = setOf("AliExpress", "Pinduoduo", "Ozon", "Wildberries", "Temu", "Amazon", "Яндекс Маркет", "Kaspi", "Lamoda", "eBay", "Etsy", "Discogs")

    fun of(host: String): String {
        val h = host.lowercase().removePrefix("www.")
        return rules.firstOrNull { h.contains(it.first) }?.second ?: h.ifBlank { "Другое" }.replaceFirstChar { it.uppercase() }
    }

    fun isShop(name: String) = name in shops
}

private data class LinkItem(val row: LinkRow, val data: LinkData, val store: String)

@Composable
fun LinksPage(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    val rows by remember { app.db.blocks().observeLinks() }.collectAsState(emptyList())
    val folders by remember { app.db.org().observeFolders() }.collectAsState(emptyList())
    var store by rememberSaveable { mutableStateOf<String?>(null) }
    var q by rememberSaveable { mutableStateOf("") }

    val linkItems = remember(rows) {
        rows.map { r -> val d = LinkData.parse(r.text); LinkItem(r, d, Stores.of(d.host)) }.filter { it.data.url.isNotBlank() }
    }
    val counts = remember(linkItems) { linkItems.groupingBy { it.store }.eachCount().entries.sortedByDescending { it.value } }
    val shown = remember(linkItems, store, q) {
        linkItems.filter { (store == null || it.store == store) && (q.isBlank() || it.data.label.contains(q, true) || it.data.url.contains(q, true) || it.row.title.contains(q, true)) }
    }
    fun path(id: String?): String {
        val names = ArrayList<String>()
        var cur = id; var guard = 0
        while (cur != null && guard++ < 8) {
            val f = folders.firstOrNull { it.id == cur } ?: break
            names.add(0, f.name); cur = f.parentId
        }
        return names.joinToString(" › ")
    }

    Column(Modifier.fillMaxSize()) {
        Text("Все ссылки из заметок, разложенные по магазинам и сервисам. Нажмите на ссылку, чтобы открыть, или на значок справа, чтобы перейти к заметке.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Поиск по ссылкам") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(selected = store == null, onClick = { store = null }, label = { Text("Все (${linkItems.size})") }) }
            items(counts, key = { it.key }) { e -> FilterChip(selected = store == e.key, onClick = { store = if (store == e.key) null else e.key }, label = { Text("${e.key} (${e.value})") }) }
        }
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(if (linkItems.isEmpty()) "Ссылок пока нет. Добавляйте их в заметки кнопкой со значком ссылки, или поделитесь ссылкой из другого приложения в Sofi." else "Ничего не найдено",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val grouped = shown.groupBy { it.store }
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                grouped.forEach { (s, list) ->
                    if (store == null) item(key = "h_$s") {
                        Text(s, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                    }
                    items(list, key = { it.row.id }) { it2 ->
                        val accent = MaterialTheme.colorScheme.primary
                        val shape = RoundedCornerShape(22.dp)
                        Row(
                            Modifier.fillMaxWidth().clip(shape).background(accent.copy(alpha = .10f))
                                .clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it2.data.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(38.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                                Text(it2.store.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(it2.data.label, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val where = listOf(it2.row.title.ifBlank { "Без названия" }, path(it2.row.folderId)).filter { x -> x.isNotBlank() }.joinToString(" · ")
                                Text(where, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onOpen(it2.row.noteId) }) { Icon(Icons.Outlined.StickyNote2, "Открыть заметку") }
                        }
                    }
                }
            }
        }
    }
}
