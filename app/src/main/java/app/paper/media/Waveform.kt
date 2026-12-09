package app.paper.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** Форма звука для плеера: пики по ~200 отрезкам. Считается один раз и кладётся рядом с файлом (.wave). */
object Waveform {
    private const val BUCKETS = 200

    suspend fun load(file: File, durationMs: Long): FloatArray? = withContext(Dispatchers.IO) {
        val cache = File(file.path + ".wave")
        try {
            if (cache.exists() && cache.length() == BUCKETS.toLong()) {
                return@withContext cache.readBytes().let { b -> FloatArray(BUCKETS) { (b[it].toInt() and 0xFF) / 255f } }
            }
        } catch (_: Throwable) { }
        val p = compute(file, durationMs * 1000) ?: return@withContext null
        runCatching { cache.writeBytes(ByteArray(BUCKETS) { (p[it] * 255f).toInt().coerceIn(0, 255).toByte() }) }
        p
    }

    private fun compute(f: File, durationUsHint: Long): FloatArray? {
        var ex: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            ex = MediaExtractor().apply { setDataSource(f.path) }
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val tf = ex.getTrackFormat(i)
                if (tf.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; fmt = tf; break }
            }
            if (track < 0 || fmt == null) return null
            ex.selectTrack(track)
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else durationUsHint
            if (durUs <= 0) return null
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0)
            codec.start()
            val peaks = FloatArray(BUCKETS)
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var guard = 0
            while (!outDone && guard < 2_000_000) {
                guard++
                if (!inDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) { codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000)
                if (oi >= 0) {
                    if (info.size > 0) {
                        val ob = codec.getOutputBuffer(oi)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val sb = ob.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val b = ((info.presentationTimeUs.toDouble() / durUs) * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
                        var m = 0
                        while (sb.hasRemaining()) { val v = abs(sb.get().toInt()); if (v > m) m = v }
                        val level = m / 32768f
                        if (level > peaks[b]) peaks[b] = level
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
            val top = peaks.maxOrNull() ?: 0f
            if (top <= 0f) return null
            return FloatArray(BUCKETS) { sqrt(peaks[it] / top) }
        } catch (e: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { ex?.release() }
        }
    }
}
