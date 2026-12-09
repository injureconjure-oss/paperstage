package app.paper.capture

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.paper.PaperApp
import app.paper.core.theme.PaperTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Окно запуска захвата: выбор «звук телефона» или «видео экрана», затем системное согласие на запись экрана.
 * Открывается из плитки в шторке, из редактора заметки и из «Мыслей». Если захват уже идёт, предлагает остановить.
 */
class CaptureActivity : ComponentActivity() {
    companion object {
        /** sourceId и posMs: запись станет новой мыслью этого источника (песня, фильм) с таймкодом posMs, а клип откроется внутри её заметки. */
        fun createIntent(ctx: Context, noteId: String?, title: String? = null, sourceId: String? = null, posMs: Long = -1L): Intent =
            Intent(ctx, CaptureActivity::class.java).putExtra("noteId", noteId.orEmpty()).putExtra("title", title.orEmpty())
                .putExtra("srcId", sourceId.orEmpty()).putExtra("srcPos", posMs)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private var video = false
    private var mic = false
    private var srcId = ""
    private var srcPos = -1L
    private var noteId = ""
    private var title = ""

    private val projLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java).setAction(CaptureService.START)
                .putExtra("code", res.resultCode).putExtra("data", data)
                .putExtra("video", video).putExtra("audio", true).putExtra("mic", mic)
                .putExtra("srcId", srcId).putExtra("srcPos", srcPos)
                .putExtra("noteId", noteId).putExtra("title", title)
            try { ContextCompat.startForegroundService(this, i) }
            catch (e: Exception) { Toast.makeText(this, "Не удалось начать: ${e.message}", Toast.LENGTH_LONG).show() }
        } else Toast.makeText(this, "Захват отменён", Toast.LENGTH_SHORT).show()
        finish()
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasAudioPermission()) askProjection()
        else { Toast.makeText(this, "Без доступа к микрофону Android не даёт записать звук телефона", Toast.LENGTH_LONG).show(); finish() }
    }

    private fun hasAudioPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun askProjection() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try { projLauncher.launch(mpm.createScreenCaptureIntent()) }
        catch (e: Exception) { Toast.makeText(this, "Захват экрана недоступен: ${e.message}", Toast.LENGTH_LONG).show(); finish() }
    }

    private fun begin(mode: String) {
        video = mode == "video"
        mic = mode == "mic"
        // для звука телефона нужно разрешение RECORD_AUDIO, для уведомления с кнопкой «Стоп» — POST_NOTIFICATIONS
        if (hasAudioPermission()) askProjection()
        else permLauncher.launch(buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PaperApp
        noteId = intent.getStringExtra("noteId").orEmpty()
        title = intent.getStringExtra("title").orEmpty()
        srcId = intent.getStringExtra("srcId").orEmpty()
        srcPos = intent.getLongExtra("srcPos", -1L)
        val settings = runBlocking { app.themeRepo.flow.first() }
        setContent {
            PaperTheme(settings, applySystemBars = false) {
                val st by CaptureState.state.collectAsState()
                var mode by remember { mutableStateOf("audio") }
                if (st.recording) {
                    AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text("Идёт запись") },
                        text = { Text("Остановить и сохранить клип в заметку?") },
                        confirmButton = { TextButton(onClick = {
                            startService(Intent(this@CaptureActivity, CaptureService::class.java).setAction(CaptureService.STOP)); finish()
                        }) { Text("Стоп и сохранить") } },
                        dismissButton = { TextButton(onClick = { finish() }) { Text("Продолжить запись") } }
                    )
                } else {
                    AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text("Записать с телефона") },
                        text = {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = mode == "audio", onClick = { mode = "audio" }, label = { Text("Звук телефона (Spotify, YouTube, плеер)") })
                                FilterChip(selected = mode == "mic", onClick = { mode = "mic" }, label = { Text("Через микрофон (если Spotify или YouTube дают тишину)") })
                                FilterChip(selected = mode == "video", onClick = { mode = "video" }, label = { Text("Видео экрана + звук отдельным файлом") })
                                Text(
                                    "Включите нужное на телефоне, нажмите «Начать», вернитесь в плеер. Остановить запись можно в шторке уведомлений. " +
                                        "Spotify и YouTube могут запрещать запись своего звука, тогда выберите «Через микрофон»: он записывает то, что звучит из динамика (без наушников).",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                CaptureState.error.value?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                if (Build.VERSION.SDK_INT < 29 && mode == "audio") Text("Запись звука других приложений работает на Android 10 и новее.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        confirmButton = { TextButton(enabled = Build.VERSION.SDK_INT >= 29 || mode == "video", onClick = { begin(mode) }) { Text("Начать") } },
                        dismissButton = { TextButton(onClick = { finish() }) { Text("Отмена") } }
                    )
                }
            }
        }
    }
}
