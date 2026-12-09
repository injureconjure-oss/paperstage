package app.paper.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.paper.database.FolderEntity
import app.paper.notes.HomeViewModel
import app.paper.security.LocalRequireUnlock
import app.paper.security.SecurityStore
import android.widget.Toast

fun flattenFolders(all: List<FolderEntity>, parent: String? = null, depth: Int = 0): List<Pair<FolderEntity, Int>> =
    all.filter { it.parentId == parent }.sortedBy { it.name }.flatMap { listOf(it to depth) + flattenFolders(all, it.id, depth + 1) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderSheet(vm: HomeViewModel, folders: List<FolderEntity>, selected: String?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val requireUnlock = LocalRequireUnlock.current
    var editing by remember { mutableStateOf<FolderEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item { Text("Папки", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp)) }
            item {
                ListItem(headlineContent = { Text("Все заметки") }, leadingContent = { Icon(Icons.Outlined.Notes, null) },
                    modifier = Modifier.clickable { vm.setFolder(null); onDismiss() })
            }
            items(flattenFolders(folders), key = { it.first.id }) { (f, depth) ->
                ListItem(
                    headlineContent = { Text(f.name, color = if (f.id == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { Icon(if (f.isPrivate) Icons.Outlined.Lock else Icons.Outlined.Folder, null) },
                    trailingContent = { IconButton(onClick = { editing = f }) { Icon(Icons.Outlined.Edit, "Изменить") } },
                    modifier = Modifier.padding(start = (depth * 20).dp).clickable {
                        if (f.isPrivate) requireUnlock { vm.setFolder(f.id); onDismiss() } else { vm.setFolder(f.id); onDismiss() }
                    })
            }
            item { TextButton(onClick = { creating = true }) { Icon(Icons.Outlined.CreateNewFolder, null); Spacer(Modifier.width(6.dp)); Text("Новая папка") }; Spacer(Modifier.height(24.dp)) }
        }
    }
    if (creating) FolderDialog(null, folders, onDismiss = { creating = false }, onSave = { name, parent, priv, hid ->
        if (priv && !SecurityStore.hasPin(ctx)) Toast.makeText(ctx, "Сначала задайте PIN: Ещё → Безопасность", Toast.LENGTH_LONG).show()
        else vm.saveFolder(FolderEntity(java.util.UUID.randomUUID().toString(), name, parent, null, priv, System.currentTimeMillis(), hid)); creating = false
    }, onDelete = null)
    editing?.let { f -> FolderDialog(f, folders, onDismiss = { editing = null }, onSave = { name, parent, priv, hid ->
        if (priv && !f.isPrivate && !SecurityStore.hasPin(ctx)) Toast.makeText(ctx, "Сначала задайте PIN: Ещё → Безопасность", Toast.LENGTH_LONG).show()
        else { vm.saveFolder(f.copy(name = name, parentId = parent, isPrivate = priv)); if (hid != f.hidden) vm.setFolderHidden(f, hid) }; editing = null
    }, onDelete = { vm.deleteFolder(f); editing = null }) }
}

@Composable
private fun FolderDialog(f: FolderEntity?, all: List<FolderEntity>, onDismiss: () -> Unit, onSave: (String, String?, Boolean, Boolean) -> Unit, onDelete: (() -> Unit)?) {
    var hid by remember { mutableStateOf(f?.hidden ?: false) }
    var name by remember { mutableStateOf(f?.name ?: "") }
    var parent by remember { mutableStateOf(f?.parentId) }
    var priv by remember { mutableStateOf(f?.isPrivate ?: false) }
    fun descendants(id: String): Set<String> = all.filter { it.parentId == id }.flatMap { setOf(it.id) + descendants(it.id) }.toSet()
    val blocked = if (f != null) descendants(f.id) + f.id else emptySet()
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (f == null) "Новая папка" else "Папка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Название") })
                Text("Вложить в", style = MaterialTheme.typography.labelSmall)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(selected = parent == null, onClick = { parent = null }, label = { Text("Корень") }) }
                    items(all.filter { it.id !in blocked }, key = { it.id }) { p -> FilterChip(selected = parent == p.id, onClick = { parent = p.id }, label = { Text(p.name) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Приватная (скрыта, нужен PIN)", Modifier.weight(1f)); Switch(priv, { priv = it }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Скрытая (с подпапками, без PIN)", Modifier.weight(1f)); Switch(hid, { hid = it }) }
                onDelete?.let { TextButton(onClick = it) { Text("Удалить папку (заметки останутся)", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), parent, priv, hid) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}
