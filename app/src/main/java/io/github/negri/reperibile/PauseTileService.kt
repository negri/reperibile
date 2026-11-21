package io.github.negri.reperibile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Riquadro delle Impostazioni rapide: un tocco mette in pausa TUTTI gli allarmi
 * (anche quelli delle persone prioritarie), un altro tocco li riattiva.
 */
class PauseTileService : TileService() {

    override fun onStartListening() {
        updateTile()
    }

    override fun onClick() {
        PauseControl.toggle(this)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val settings = AppSettings(this)
        tile.state = if (settings.isPaused) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.subtitle = PauseControl.statusText(this)
        tile.updateTile()
    }
}
