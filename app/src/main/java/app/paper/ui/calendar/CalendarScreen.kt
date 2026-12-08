package app.paper.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.database.NoteEntity
import java.text.DateFormat
import java.time.*
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Date
import java.util.Locale

/** Month calendar: dots mark days when notes were created, edited or have reminders. */
@Composable
fun CalendarScreen(onOpen: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as PaperApp
    val notes by app.db.notes().observeCalendar().collectAsState(emptyList())
    val reminders by app.db.org().observeAllReminders().collectAsState(emptyList())
    var monthStr by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selStr by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val month = YearMonth.parse(monthStr); val selected = LocalDate.parse(selStr)
    val zone = ZoneId.systemDefault()
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val created = remember(notes) { notes.groupBy { day(it.createdAt) } }
    val edited = remember(notes) { notes.groupBy { day(it.updatedAt) } }
    val rem = remember(reminders) { reminders.groupBy { day(it.fireAt) } }
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
    val today = LocalDate.now()
    val color = MaterialTheme.colorScheme

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Календарь", style = MaterialTheme.typography.headlineLarge)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                IconButton(onClick = { monthStr = month.minusMonths(1).toString() }) { Icon(Icons.Outlined.ChevronLeft, "Назад") }
                Text(month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() } + " " + month.year,
                    Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { monthStr = month.plusMonths(1).toString() }) { Icon(Icons.Outlined.ChevronRight, "Вперёд") }
            }
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) Text(first.plus(i.toLong()).getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()),
                    Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = color.onSurfaceVariant)
            }
            val cells = lead + month.lengthOfMonth(); val rows = (cells + 6) / 7
            for (r in 0 until rows) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                for (c in 0 until 7) {
                    val dn = r * 7 + c - lead + 1
                    if (dn < 1 || dn > month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                    else {
                        val d = month.atDay(dn); val sel = d == selected
                        Column(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                            .background(if (sel) color.primary else androidx.compose.ui.graphics.Color.Transparent)
                            .border(if (d == today && !sel) 1.dp else 0.dp, color.primary, CircleShape)
                            .clickable { selStr = d.toString() }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("$dn", color = if (sel) color.onPrimary else color.onSurface)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
                                val dot = if (sel) color.onPrimary else color.primary
                                if (created.containsKey(d)) Box(Modifier.size(4.dp).clip(CircleShape).background(dot))
                                if (edited.containsKey(d) && !created.containsKey(d)) Box(Modifier.size(4.dp).clip(CircleShape).background(dot.copy(alpha = .5f)))
                                if (rem.containsKey(d)) Box(Modifier.size(4.dp).border(1.dp, dot, CircleShape))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(DateFormat.getDateInstance(DateFormat.FULL).format(Date.from(selected.atStartOfDay(zone).toInstant())), style = MaterialTheme.typography.titleMedium)
            Text("● создана   ◐ изменена   ○ напоминание", style = MaterialTheme.typography.labelSmall, color = color.onSurfaceVariant)
        }
        val c = created[selected].orEmpty(); val e = edited[selected].orEmpty().filter { n -> c.none { it.id == n.id } }
        val rs = rem[selected].orEmpty()
        if (c.isEmpty() && e.isEmpty() && rs.isEmpty()) item { Text("В этот день ничего нет", Modifier.padding(top = 12.dp), color = color.onSurfaceVariant) }
        if (c.isNotEmpty()) { item { Section("Создано") }; items(c, key = { "c" + it.id }) { DayNote(it, onOpen) } }
        if (e.isNotEmpty()) { item { Section("Изменено") }; items(e, key = { "e" + it.id }) { DayNote(it, onOpen) } }
        if (rs.isNotEmpty()) {
            item { Section("Напоминания") }
            items(rs, key = { "r" + it.id }) { r ->
                val n = notes.firstOrNull { it.id == r.noteId }
                ListItem(headlineContent = { Text(n?.title?.ifBlank { "Без названия" } ?: "Заметка") },
                    supportingContent = { Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(r.fireAt))) },
                    modifier = Modifier.clickable { onOpen(r.noteId) })
            }
        }
    }
}

@Composable private fun Section(t: String) = Text(t, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))

@Composable
private fun DayNote(n: NoteEntity, onOpen: (String) -> Unit) = ListItem(
    headlineContent = { Text(n.title.ifBlank { "Без названия" }, maxLines = 1) },
    supportingContent = { Text(if (n.locked) "Заметка защищена" else n.preview.replace('\n', ' '), maxLines = 1) },
    modifier = Modifier.clickable { onOpen(n.id) })
