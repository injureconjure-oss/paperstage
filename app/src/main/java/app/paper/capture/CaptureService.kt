package app.paper.capture

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import app.paper.MainActivity
import app.paper.PaperApp
import app.paper.database.AttachmentEntity
import app.paper.database.BlockEntity
import app.paper.database.NoteEntity
import app.paper.editor.BT
import app.paper.media.AttachMeta
import app.paper.media.RecorderState
import app.paper.thoughts.NowPlaying
import app.paper.thoughts.ThoughtNotes
import app.paper.thoughts.ThoughtOps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Какая заметка сейчас открыта в редакторе: туда клип вставляет сам редактор, в остальные заметки сервис пишет прямо в базу. */
object OpenEditor {
    @Volatile var noteId: String? = null
}

object CaptureState {
    data class S(val recording: Boolean = false, val elapsedMs: Long = 0L, val noteId: String? = null, val video: Boolean = false)
    val state = MutableStateFlow(S())
    /** Причина, по которой захват не удалось начать (показывается тостом и в диалоге). */
    val error = MutableStateFlow<String?>(null)
}

/**
 * Захват того, что играет и показывается на телефоне:
 *  • звук других приложений (Spotify, YouTube, плееры…) через AudioPlaybackCapture, пишется в WAV;
 *  • видео экрана через MediaProjection (mp4). Звук телефона при этом пишется отдельным файлом рядом с видео.
 * Приложения вправе запретить захват своего звука (защита DRM): тогда получится тишина, и мы об этом сообщим.
 */
class CaptureService : Service() {
    companion object {
        const val START = "app.paper.cap.START"
        const val STOP = "app.paper.cap.STOP"
        private const val CH = "capture"
        private const val NID = 43
        private const val NID_DONE = 44
        private const val RATE = 44_100
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var videoFile: File? = null
    private var audioRec: AudioRecord? = null
    private var audioThread: Thread? = null
    @Volatile private var audioRunning = false
    @Volatile private var audioPeak = 0
    private var wavFile: File? = null
    private var wantVideo = false
    private var wantAudio = true
    private var noteId = ""
    private var title = ""
    private var srcId = ""
    private var srcPos = -1L
    private var micMode = false
    private var wavChannels = 2
    private var startedAt = 0L
    private var finishing = false

    private val tick = object : Runnable {
        override fun run() {
            val s = CaptureState.state.value
            if (s.recording) CaptureState.state.value = s.copy(elapsedMs = SystemClock.elapsedRealtime() - startedAt)
            handler.postDelayed(this, 250)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            START -> if (i != null) start(i)
            STOP -> finish()
            else -> if (projection == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Захват экрана и звука", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, CaptureService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH).setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle(if (wantVideo) "Sofi: идёт запись экрана" else if (micMode) "Sofi: идёт запись через микрофон" else "Sofi: идёт запись звука телефона")
            .setContentText("Нажмите «Стоп», чтобы сохранить клип в заметку")
            .setContentIntent(open).setOngoing(true)
            .addAction(0, "Стоп и сохранить", stop).build()
    }

    private fun fail(msg: String) {
        finishing = true
        CaptureState.error.value = msg
        cleanup()
        CaptureState.state.value = CaptureState.S()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun cleanup() {
        handler.removeCallbacks(tick)
        audioRunning = false
        runCatching { audioThread?.join(1500) }
        audioThread = null; audioRec = null
        recorder?.let { runCatching { it.release() } }; recorder = null
        display?.let { runCatching { it.release() } }; display = null
        projection?.let { runCatching { it.stop() } }; projection = null
    }

    private fun start(i: Intent) {
        if (projection != null) return
        finishing = false
        CaptureState.error.value = null
        val code = i.getIntExtra("code", 0)
        val data = IntentCompat.getParcelableExtra(i, "data", Intent::class.java)
        wantVideo = i.getBooleanExtra("video", false)
        wantAudio = i.getBooleanExtra("audio", true) && Build.VERSION.SDK_INT >= 29
        noteId = i.getStringExtra("noteId").orEmpty()
        title = i.getStringExtra("title").orEmpty()
        srcId = i.getStringExtra("srcId").orEmpty()
        srcPos = i.getLongExtra("srcPos", -1L)
        micMode = i.getBooleanExtra("mic", false) && Build.VERSION.SDK_INT >= 29
        if (data == null) { fail("Нет разрешения на захват экрана"); return }
        try {
            ServiceCompat.startForeground(this, NID, notification(),
                if (Build.VERSION.SDK_INT >= 30 && micMode) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0)
        } catch (e: Throwable) { fail(e.message ?: e.javaClass.simpleName); return }
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p = mpm.getMediaProjection(code, data) ?: throw IllegalStateException("MediaProjection недоступен")
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { handler.post { if (!finishing) finish() } }
            }, handler)
            projection = p
            val dir = File(cacheDir, "capture").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            if (wantVideo) startVideo(p, File(dir, "screen_$stamp.mp4"))
            if (wantAudio) { wavFile = File(dir, "audio_$stamp.wav"); startAudio(p, wavFile!!) }
            startedAt = SystemClock.elapsedRealtime()
            CaptureState.state.value = CaptureState.S(true, 0L, noteId.ifEmpty { null }, wantVideo)
            handler.post(tick)
        } catch (e: Throwable) {
            fail(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
        }
    }

    private fun startVideo(p: MediaProjection, f: File) {
        val dm = resources.displayMetrics
        val sc = min(1f, 1280f / max(dm.widthPixels, dm.heightPixels))
        val w = ((dm.widthPixels * sc).toInt() / 2) * 2
        val h = ((dm.heightPixels * sc).toInt() / 2) * 2
        val mr = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            mr.setVideoSize(w, h)
            mr.setVideoFrameRate(30)
            mr.setVideoEncodingBitRate(4_000_000)
            mr.setOutputFile(f.path)
            mr.prepare()
            display = p.createVirtualDisplay("sofi-capture", w, h, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, mr.surface, null, handler)
            mr.start()
        } catch (e: Exception) { runCatching { mr.release() }; throw e }
        recorder = mr
        videoFile = f
    }

    @SuppressLint("MissingPermission")
    private fun startAudio(p: MediaProjection, f: File) {
        if (Build.VERSION.SDK_INT < 29) return
        startAudio29(p, f)
    }

    @RequiresApi(29)
    @SuppressLint("MissingPermission")
    private fun startAudio29(p: MediaProjection, f: File) {
        val chMask = if (micMode) AudioFormat.CHANNEL_IN_MONO else AudioFormat.CHANNEL_IN_STEREO
        wavChannels = if (micMode) 1 else 2
        val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(chMask).build()
        val minBuf = AudioRecord.getMinBufferSize(RATE, chMask, AudioFormat.ENCODING_PCM_16BIT)
        val builder = AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(max(minBuf, 8192) * 4)
        if (micMode) {
            // запасной путь для приложений, запретивших запись своего звука: пишем то, что слышит микрофон (динамик телефона, без наушников)
            builder.setAudioSource(MediaRecorder.AudioSource.MIC)
        } else {
            builder.setAudioPlaybackCaptureConfig(
                AudioPlaybackCaptureConfiguration.Builder(p)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
            )
        }
        val rec = builder.build()
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); throw IllegalStateException("Не удалось начать захват звука") }
        audioRec = rec
        audioPeak = 0
        audioRunning = true
        audioThread = Thread {
            val buf = ByteArray(8192)
            try {
                RandomAccessFile(f, "rw").use { raf ->
                    raf.setLength(0)
                    raf.write(ByteArray(44))
                    rec.startRecording()
                    var total = 0L
                    while (audioRunning) {
                        val n = rec.read(buf, 0, buf.size)
                        if (n > 0) {
                            raf.write(buf, 0, n); total += n
                            var peak = audioPeak
                            var k = 0
                            while (k + 1 < n) {
                                val s = ((buf[k + 1].toInt() shl 8) or (buf[k].toInt() and 0xFF)).toShort().toInt()
                                val a = abs(s); if (a > peak) peak = a
                                k += 2
                            }
                            audioPeak = peak
                        } else if (n < 0) break
                    }
                    runCatching { rec.stop() }
                    rec.release()
                    raf.seek(0)
                    raf.write(wavHeader(total, RATE, wavChannels))
                }
            } catch (_: Throwable) { runCatching { rec.release() } }
        }.also { it.start() }
    }

    private fun wavHeader(dataLen: Long, rate: Int, ch: Int): ByteArray {
        val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt((dataLen + 36).toInt()); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(ch.toShort())
        b.putInt(rate); b.putInt(rate * ch * 2); b.putShort((ch * 2).toShort()); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(dataLen.toInt())
        return b.array()
    }

    private fun finish() {
        if (finishing) return
        finishing = true
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        val wasVideo = wantVideo
        // сначала останавливаем запись, потом проекцию
        handler.removeCallbacks(tick)
        audioRunning = false
        runCatching { audioThread?.join(2000) }
        audioThread = null
        val silent = wantAudio && !micMode && audioPeak < 8
        var videoOk = videoFile != null
        recorder?.let { r -> try { r.stop() } catch (_: Exception) { videoOk = false }; runCatching { r.release() } }
        recorder = null
        display?.let { runCatching { it.release() } }; display = null
        projection?.let { runCatching { it.stop() } }; projection = null
        val video = videoFile?.takeIf { videoOk && it.exists() && it.length() > 0 }
        val wav = wavFile?.takeIf { it.exists() && it.length() > 44 }
        videoFile = null; wavFile = null
        val nid = noteId; val ttl = title; val sid = srcId; val spos = srcPos; val mic = micMode
        CaptureState.state.value = CaptureState.S()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
        if (video == null && wav == null) { CaptureState.error.value = "Запись получилась пустой"; return }
        val app = application as PaperApp
        scope.launch {
            val stamp = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
            // запуск с карточки «Сейчас играет» или из источника в «Мыслях»: клип попадает в заметку новой мысли этого источника
            var existing = nid
            if (existing.isEmpty() && sid.isNotEmpty()) {
                existing = runCatching {
                    val tid = ThoughtOps.addToSource(app, sid, "", spos.takeIf { it >= 0L }, "Запись")
                    val th = app.db.thoughts().thoughtById(tid)
                    if (th != null) ThoughtNotes.ensure(app, th) else ""
                }.getOrDefault("")
            }
            val created = existing.isEmpty()
            val target = if (created) UUID.randomUUID().toString() else existing
            val metas = ArrayList<AttachMeta>()
            try {
                if (video != null) metas.add(ClipFiles.attach(app, target, video, "Экран $stamp", "VIDEO", "video/mp4", true))
                if (wav != null) metas.add(ClipFiles.attach(app, target, wav, if (mic) "Звук с микрофона $stamp" else "Звук телефона $stamp", "AUDIO", "audio/wav", true))
            } catch (e: Throwable) { CaptureState.error.value = "Не удалось сохранить клип: ${e.message}"; return@launch }
            if (created) {
                val now = System.currentTimeMillis()
                val list = ArrayList<BlockEntity>()
                for (m in metas) {
                    app.db.attachments().upsert(AttachmentEntity(m.id, target, m.kind, m.name, m.mime, "attachments/$target/${m.file}",
                        m.thumb?.let { "attachments/$target/$it" }, m.size, m.durationMs, now))
                    list.add(BlockEntity(UUID.randomUUID().toString(), target, list.size, m.kind, if (m.kind == BT.AUDIO) m.name else "", "[]", m.id, false))
                }
                list.add(BlockEntity(UUID.randomUUID().toString(), target, list.size, BT.PARAGRAPH, "", "[]", null, false))
                val noteTitle = ttl.ifBlank { if (wasVideo) "Запись экрана $stamp" else "Звук телефона $stamp" }
                app.notes.save(NoteEntity(id = target, title = noteTitle, preview = metas.joinToString("\n") { it.name }.take(280),
                    searchText = metas.joinToString("\n") { it.name },
                    hasVideo = metas.any { it.kind == BT.VIDEO }, hasAudio = metas.any { it.kind == BT.AUDIO },
                    createdAt = now, updatedAt = now), list)
                // клип с названием трека (или записанный, пока играет трек) виден и в «Мыслях», а не только в «Заметках»
                runCatching {
                    val np = if (ttl.isBlank() && !wasVideo) NowPlaying.current(app)?.takeIf { it.playing } else null
                    val srcTitle = ttl.ifBlank { np?.display.orEmpty() }
                    if (srcTitle.isNotBlank()) {
                        val tsid = if (np != null) ThoughtOps.sourceFor(app, np) else ThoughtOps.sourceForTitle(app, srcTitle)
                        ThoughtOps.addToSource(app, tsid, "", null, "Запись", null, target)
                    }
                }
            } else if (OpenEditor.noteId == target) {
                // заметка открыта в редакторе: он сам вставит клипы, как вставляет записи диктофона
                RecorderState.pending.value = RecorderState.pending.value + metas
            } else {
                // заметка закрыта: кладём клипы прямо в неё, чтобы они играли внутри заметки, а не только в «Медиа»
                try { ClipFiles.appendToNote(app, target, metas) }
                catch (e: Throwable) { CaptureState.error.value = "Клип сохранён, но не вставлен в заметку: ${e.message}" }
            }
            notifyDone(app, target, silent, metas.size)
        }
    }

    private fun notifyDone(app: Application, target: String, silent: Boolean, count: Int) {
        try {
            val nm = NotificationManagerCompat.from(app)
            val chan = NotificationChannel(CH, "Захват экрана и звука", NotificationManager.IMPORTANCE_LOW)
            app.getSystemService(NotificationManager::class.java).createNotificationChannel(chan)
            val open = Intent(app, MainActivity::class.java).setAction("app.paper.LAUNCH").putExtra("act", "OPEN").putExtra("noteId", target)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = PendingIntent.getActivity(app, 5, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val text = if (silent) "Но звук получился тихим: приложение, скорее всего, запретило запись своего звука. Попробуйте режим «Через микрофон»."
                else "Клип добавлен в заметку. Нажмите, чтобы открыть."
            val n = NotificationCompat.Builder(app, CH).setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(if (count > 1) "Sofi: клипы сохранены" else "Sofi: клип сохранён")
                .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pi).setAutoCancel(true).build()
            nm.notify(NID_DONE, n)
        } catch (_: SecurityException) { }
    }

    override fun onDestroy() {
        if (projection != null && !finishing) finish()
        super.onDestroy()
    }
}
