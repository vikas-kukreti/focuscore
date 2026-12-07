package com.focuscore

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.focuscore.data.TaskStore
import com.focuscore.data.TimerStore
import com.focuscore.model.Task

/**
 * Quick settings tile: start/pause focus from the shade. Uses the same
 * TimerStore as the app, notification and widget so every surface agrees.
 */
class FocusTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.state = if (TimerStore.current(this).isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.qs_tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_launcher)
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        if (TimerStore.current(this).isRunning) {
            TimerStore.pause(this)
        } else {
            // Focus the first open task; fall back to an ad-hoc session when the
            // list is empty so the tile always does something useful.
            val task = TaskStore.load(this).firstOrNull { !it.done && it.parentId == null }
                ?: Task(id = System.currentTimeMillis(), title = getString(R.string.qs_tile_start))
            TimerStore.start(this, task)
        }
        // Optimistically toggle; onStartListening reconciles against prefs.
        tile.state = if (TimerStore.current(this).isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
