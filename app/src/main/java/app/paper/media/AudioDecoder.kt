package app.paper.media

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

private fun MediaFormat.int(key: String, fallback: Int) = if (containsKey(key)) getInteger(key) else fallback

private fun readPcm(buf: ByteBuffer, float: Boolean): ShortArray {
    val b = buf.order(ByteOrder.nativeOrder())
    return if (float) {
        val f = b.asFloatBuffer()
        ShortArray(f.remaining()) { (f.get().coerceIn(-1f, 1f) * 32767).toInt().toShort() }
    } else {
        val s = b.asShortBuffer()
        ShortArray(s.remaining()).also { s.get(it) }
    }
}

/**
 * Распаковывает звук файла (m4a, mp3, ogg/opus, wav, flac, amr…) в моно PCM и отдаёт кусками:
 * отсчёты, частота, позиция в микросекундах.
 */
fun decodeAudio(file: File, onChunk: (ShortArray, Int, Long) -> Unit) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(file.path)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw IOException("в файле нет звука")
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        var rate = format.int(MediaFormat.KEY_SAMPLE_RATE, 16000)
        var channels = format.int(MediaFormat.KEY_CHANNEL_COUNT, 1)
        var float = format.int(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_FLOAT

        if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) { // WAV: отсчёты уже не сжаты
            val buf = ByteBuffer.allocateDirect(maxOf(format.int(MediaFormat.KEY_MAX_INPUT_SIZE, 0), 1 shl 18))
            while (true) {
                buf.clear()
                val n = extractor.readSampleData(buf, 0)
                if (n < 0) break
                buf.position(0); buf.limit(n)
                onChunk(toMono(readPcm(buf, float), channels), rate, extractor.sampleTime)
                extractor.advance()
            }
            return
        }

        val dec = MediaCodec.createDecoderByType(mime)
        codec = dec
        dec.configure(format, null, null, 0)
        dec.start()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var idle = 0
        while (true) {
            if (!inputDone) {
                val i = dec.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val n = extractor.readSampleData(dec.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true
                    } else {
                        dec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance()
                    }
                }
            }
            val o = dec.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = dec.outputFormat
                rate = f.int(MediaFormat.KEY_SAMPLE_RATE, rate)
                channels = f.int(MediaFormat.KEY_CHANNEL_COUNT, channels)
                float = f.int(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_FLOAT
            } else if (o >= 0) {
                idle = 0
                val out = dec.getOutputBuffer(o)!!
                out.position(info.offset); out.limit(info.offset + info.size)
                val pcm = readPcm(out.slice(), float)
                val last = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                dec.releaseOutputBuffer(o, false)
                if (pcm.isNotEmpty()) onChunk(toMono(pcm, channels), rate, info.presentationTimeUs)
                if (last) break
            } else if (inputDone && ++idle > 500) break // декодер не прислал признак конца
        }
    } finally {
        codec?.let { runCatching { it.stop() }; it.release() }
        extractor.release()
    }
}
