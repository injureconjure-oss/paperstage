package app.paper.security

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity

@Composable
fun UnlockDialog(onSuccess: () -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val bio = SecurityStore.biometric(ctx) && SecurityStore.biometricAvailable(ctx)
    LaunchedEffect(Unit) { if (bio && ctx is FragmentActivity) promptBiometric(ctx, onSuccess) }
    AlertDialog(
        onDismissRequest = onCancel, title = { Text("Введите PIN") },
        text = {
            Column {
                OutlinedTextField(pin, { if (it.length <= 8 && it.all(Char::isDigit)) { pin = it; error = null } }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), isError = error != null)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
                if (bio) TextButton(onClick = { (ctx as? FragmentActivity)?.let { promptBiometric(it, onSuccess) } }) { Text("Использовать отпечаток") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val r = SecurityStore.verify(ctx, pin)
                if (r == 0) onSuccess() else error = if (r > 0) "Слишком много попыток. Подождите $r с." else "Неверный PIN"
            }, enabled = pin.length >= 4) { Text("Открыть") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена") } }
    )
}

@Composable
fun PinSetupDialog(onDone: () -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }
    val ok = a.length in 4..8 && a == b
    AlertDialog(
        onDismissRequest = onCancel, title = { Text("Новый PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("От 4 до 8 цифр. Если забудете PIN, защищённые заметки будет не открыть.", style = MaterialTheme.typography.bodyMedium)
                for ((v, set, label) in listOf(Triple(a, { s: String -> a = s }, "PIN"), Triple(b, { s: String -> b = s }, "Повторите PIN"))) {
                    OutlinedTextField(v, { if (it.length <= 8 && it.all(Char::isDigit)) set(it) }, singleLine = true, label = { Text(label) },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                }
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { SecurityStore.setPin(ctx, a); onDone() }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена") } }
    )
}
