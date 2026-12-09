package app.paper.thoughts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Пустая служба: нужна только затем, чтобы Android разрешил читать активные медиасессии
 * (какая песня или видео играет и на какой секунде). Уведомления она не читает и не хранит.
 */
class NowPlayingService : NotificationListenerService()

data class Playing(val title: String, val artist: String, val pkg: String, val positionMs: Long, val durationMs: Long, val playing: Boolean) {
    val display: String get() = if (artist.isBlank()) title else "$artist — $title"
}

object NowPlaying {
    fun enabled(ctx: Context): Boolean = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun openSettings(ctx: Context) {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Что играет сейчас (или поставлено на паузу) в любом плеере: Spotify, YouTube, Яндекс Музыка, VLC… */
    fun current(ctx: Context): Playing? {
        if (!enabled(ctx)) return null
        return try {
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val list = msm.getActiveSessions(ComponentName(ctx, NowPlayingService::class.java))
            val c = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
            val md = c?.metadata
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim()
            if (c == null || md == null || title.isNullOrEmpty()) null else {
                val ps = c.playbackState
                var pos = ps?.position ?: 0L
                if (pos < 0L) pos = 0L
                if (ps != null && ps.state == PlaybackState.STATE_PLAYING) {
                    pos += ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
                }
                val artist = (md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "").trim()
                Playing(title, artist, c.packageName ?: "", pos.coerceAtLeast(0L), md.getLong(MediaMetadata.METADATA_KEY_DURATION), ps?.state == PlaybackState.STATE_PLAYING)
            }
        } catch (e: Exception) { null }
    }
}
