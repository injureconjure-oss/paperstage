package app.paper

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import java.io.File

/** Если прошлый запуск завершился падением, показывает текст ошибки, который можно скопировать и прислать разработчику. */
@Composable
fun CrashDialog() {
    val ctx = LocalContext.current
    val file = remember { File(ctx.filesDir, "last_crash.txt") }
    var text by remember { mutableStateOf(if (file.exists()) runCatching { file.readText() }.getOrNull() else null) }
    val t = text ?: return
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Приложение упало в прошлый раз") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(t.take(3000), fontSize = 10.sp, fontFamily = FontFamily.Monospace) } },
        confirmButton = {
            TextButton(onClick = {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("crash", t))
                Toast.makeText(ctx, "Скопировано", Toast.LENGTH_SHORT).show()
            }) { Text("Скопировать") }
        },
        dismissButton = { TextButton(onClick = { file.delete(); text = null }) { Text("Закрыть") } }
    )
}
