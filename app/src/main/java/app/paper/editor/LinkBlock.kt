package app.paper.editor

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A link block stores "title\nurl" in the block text (title may be empty). No database change needed. */
data class LinkData(val title: String, val url: String) {
    val host: String get() = runCatching { Uri.parse(url).host }.getOrNull()?.removePrefix("www.") ?: url
    val label: String get() = title.ifBlank { host }
    fun encode() = title.trim().replace("\n", " ") + "\n" + url

    companion object {
        fun parse(text: String): LinkData {
            val i = text.lastIndexOf('\n')
            return if (i < 0) LinkData("", text.trim()) else LinkData(text.substring(0, i).trim(), text.substring(i + 1).trim())
        }
        /** Adds https:// when the scheme is missing; returns null for blank input. */
        fun normalize(raw: String): String? {
            val t = raw.trim().replace("\\s".toRegex(), "")
            if (t.isEmpty()) return null
            return if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(t)) t else "https://$t"
        }
    }
}

/** The "cloud": a rounded pill with an icon, the link title and its domain. Tap opens the browser. */
@Composable
fun LinkBlock(b: EBlock, color: Color, vm: EditorViewModel) {
    val ctx = LocalContext.current
    val d = remember(b.text) { LinkData.parse(b.text) }
    var edit by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            Modifier.widthIn(max = 420.dp).clip(shape)
                .background(Brush.horizontalGradient(listOf(accent.copy(alpha = .16f), accent.copy(alpha = .06f))))
                .border(BorderStroke(1.dp, accent.copy(alpha = .35f)), shape)
                .clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Language, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(d.label, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(d.host, color = color.copy(.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { edit = true }, Modifier.size(34.dp)) { Icon(Icons.Outlined.Edit, "Изменить", tint = color.copy(.55f), modifier = Modifier.size(17.dp)) }
            IconButton(onClick = { vm.removeBlock(b.id) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.Close, "Удалить", tint = color.copy(.55f), modifier = Modifier.size(17.dp)) }
        }
    }
    if (edit) LinkDialog(initial = d, onDismiss = { edit = false }, onSave = { nd -> vm.setCaption(b.id, nd.encode()); edit = false })
}

@Composable
fun LinkDialog(initial: LinkData?, onDismiss: () -> Unit, onSave: (LinkData) -> Unit) {
    val clip = LocalClipboardManager.current
    val pasted = remember { clip.getText()?.text?.trim()?.takeIf { Regex("^(https?://|www\\.)\\S+$").matches(it) } }
    var url by remember { mutableStateOf(initial?.url ?: pasted ?: "") }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    val normalized = LinkData.normalize(url)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Добавить ссылку" else "Изменить ссылку") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(url, { url = it }, label = { Text("Адрес (https://…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(title, { title = it }, label = { Text("Название (необязательно)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = normalized != null, onClick = { onSave(LinkData(title, normalized!!)) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
