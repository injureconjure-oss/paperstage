package app.paper.media

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sqrt

object RecorderState {
    enum class Status { IDLE, RECORDING, PAUSED }
    data class S(val status: Status = Status.IDLE, val elapsedMs: Long = 0L, val noteId: String? = null)
    val state = MutableStateFlow(S())
    val amps = MutableStateFlow<List<Float>>(emptyList())
    /** Human-readable reason when recording could not start (shown in the recorder sheet). */
    val error = MutableStateFlow<String?>(null)
    /** Finished recordings waiting to be inserted into their note (survives the editor being closed). */
    val pending = MutableStateFlow<List<AttachMeta>>(emptyList())
    fun pushAmp(a: Float) { amps.value = (amps.value + sqrt(a.coerceIn(0f, 1f))).takeLast(60) }
    fun consume(id: String) { pending.value = pending.value.filter { it.id != id } }
}

/** Foreground microphone service: recording keeps running when the app is minimised or the screen is locked. */
class RecorderService : Service() {
    companion object {
        const val START = "app.paper.rec.START"; const val PAUSE = "app.paper.rec.PAUSE"
        const val RESUME = "app.paper.rec.RESUME"; const val STOP = "app.paper.rec.STOP"
        private const val CH = "recording"; private const val NID = 42
    }
    private var rec: MediaRecorder? = null
    private var out: File? = null
    private var id = ""; private var noteId = ""
    private var accum = 0L; private var segStart = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val st = RecorderState.state.value
            if (st.status == RecorderState.Status.RECORDING) {
                RecorderState.state.value = st.copy(elapsedMs = accum + (SystemClock.elapsedRealtime() - segStart))
                RecorderState.pushAmp((runCatching { rec?.maxAmplitude }.getOrNull() ?: 0) / 32767f)
            }
            handler.postDelayed(this, 80)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            START -> start(i.getStringExtra("noteId") ?: "")
            PAUSE -> pause(); RESUME -> resume(); STOP -> finish()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Запись звука", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, RecorderService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Sofi — идёт запись").setContentIntent(open).setOngoing(true)
            .addAction(0, "Стоп и сохранить", stop).build()
    }

    private fun newRecorder(path: String, simple: Boolean): MediaRecorder {
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            if (!simple) { r.setAudioEncodingBitRate(128_000); r.setAudioSamplingRate(44_100) }
            r.setOutputFile(path); r.prepare(); r.start()
        } catch (e: Exception) { runCatching { r.release() }; throw e }
        return r
    }

    private fun fail(e: Throwable) {
        RecorderState.error.value = (e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName).take(160)
        rec = null; out?.delete()
        RecorderState.state.value = RecorderState.S()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }; stopSelf()
    }

    private fun start(note: String) {
        if (rec != null) return
        RecorderState.error.value = null
        try {
            ServiceCompat.startForeground(this, NID, notification(), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        } catch (e: Throwable) { fail(e); return }
        try {
            noteId = note; id = UUID.randomUUID().toString()
            out = File(AttachmentStore.dir(this, noteId), "$id.m4a")
            // first the full-quality settings; some phones refuse them, then fall back to defaults
            rec = try { newRecorder(out!!.path, simple = false) } catch (e: Exception) { out?.delete(); newRecorder(out!!.path, simple = true) }
            accum = 0; segStart = SystemClock.elapsedRealtime()
            RecorderState.amps.value = emptyList()
            RecorderState.state.value = RecorderState.S(RecorderState.Status.RECORDING, 0, noteId)
            handler.post(tick)
        } catch (e: Throwable) { fail(e) }
    }

    private fun pause() {
        val st = RecorderState.state.value
        if (rec == null || st.status != RecorderState.Status.RECORDING) return
        try { rec!!.pause() } catch (e: Exception) { return }
        accum += SystemClock.elapsedRealtime() - segStart
        RecorderState.state.value = st.copy(status = RecorderState.Status.PAUSED, elapsedMs = accum)
    }

    private fun resume() {
        val st = RecorderState.state.value
        if (rec == null || st.status != RecorderState.Status.PAUSED) return
        try { rec!!.resume() } catch (e: Exception) { return }
        segStart = SystemClock.elapsedRealtime()
        RecorderState.state.value = st.copy(status = RecorderState.Status.RECORDING)
    }

    private fun finish() {
        val r = rec
        if (r != null) {
            if (RecorderState.state.value.status == RecorderState.Status.RECORDING) accum += SystemClock.elapsedRealtime() - segStart
            var ok = true
            try { r.stop() } catch (e: Exception) { ok = false }
            r.release(); rec = null
            val f = out
            if (ok && f != null && f.exists() && f.length() > 0) {
                val name = "Запись " + SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
                val m = AttachMeta(id, noteId, "AUDIO", name, "audio/mp4", f.name, null, f.length(), accum)
                AttachmentStore.writeMeta(this, m)
                RecorderState.pending.value = RecorderState.pending.value + m
            } else f?.delete()
        }
        handler.removeCallbacks(tick)
        RecorderState.state.value = RecorderState.S(); RecorderState.amps.value = emptyList()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }; stopSelf()
    }

    override fun onDestroy() { if (rec != null) finish(); super.onDestroy() }
}
