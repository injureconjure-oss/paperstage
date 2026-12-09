package app.paper.capture

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Плитка «Захват» в шторке: начать запись звука или экрана, а если запись идёт, то остановить и сохранить. */
class CaptureTileService : TileService() {
    override fun onStartListening() {
        qsTile?.let {
            val rec = CaptureState.state.value.recording
            it.state = if (rec) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            it.label = if (rec) "Стоп" else "Захват"
            it.updateTile()
        }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        if (CaptureState.state.value.recording) {
            startService(Intent(this, CaptureService::class.java).setAction(CaptureService.STOP))
            qsTile?.let { it.state = Tile.STATE_INACTIVE; it.label = "Захват"; it.updateTile() }
            return
        }
        val i = CaptureActivity.createIntent(this, null)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 88, i, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(i)
    }
}
