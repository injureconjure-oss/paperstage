package app.paper.ui.links

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.paper.PaperApp
import app.paper.export.Bookmarks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BookmarksPage() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PaperApp
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val html = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                    Bookmarks.import(app, html)
                }.getOrNull()
            }
            busy = false
            Toast.makeText(ctx, if (r == null) "Не удалось прочитать файл" else if (r.second == 0) "В файле не найдено закладок" else "Создано заметок: ${r.first}, закладок: ${r.second}", Toast.LENGTH_LONG).show()
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val html = Bookmarks.export(app)
                    ctx.contentResolver.openOutputStream(uri)!!.use { it.write(html.toByteArray()) }
                }.isSuccess
            }
            busy = false
            Toast.makeText(ctx, if (ok) "Закладки сохранены" else "Не удалось сохранить", Toast.LENGTH_LONG).show()
        }
    }

    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Импорт", style = MaterialTheme.typography.titleMedium)
        Text("Выберите файл закладок bookmarks.html. В Chrome на компьютере: Закладки → Диспетчер закладок → ⋮ → «Экспорт закладок». " +
            "Подойдут и Edge, Firefox, Safari, Opera. Каждая папка верхнего уровня станет заметкой в папке «Закладки», каждая закладка ссылкой-облачком.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(enabled = !busy, onClick = { pick.launch(arrayOf("text/html", "*/*")) }) { Text(if (busy) "Подождите…" else "Импортировать закладки") }
        Spacer(Modifier.height(8.dp))
        Text("Экспорт", style = MaterialTheme.typography.titleMedium)
        Text("Все ссылки из ваших заметок сохраняются в bookmarks.html. Файл можно импортировать в Chrome: ⋮ → Закладки → Диспетчер закладок → ⋮ → «Импорт закладок». " +
            "Скрытые заметки попадают в файл, только если включён показ скрытых.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(enabled = !busy, onClick = { save.launch("sofi-bookmarks.html") }) { Text("Экспортировать ссылки") }
    }
}
