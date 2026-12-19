package com.markfoundry.shelf

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log

/**
 * Quick Settings tile "App Library": opens the standalone Library and collapses the shade. On a locked phone it
 * asks to unlock first. No permission is needed: the system binds the tile with BIND_QUICK_SETTINGS_TILE.
 */
class LibraryTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        try {
            qsTile?.apply {
                label = LABEL
                icon = Icon.createWithResource(this@LibraryTileService, R.drawable.ic_tile_library)
                state = Tile.STATE_INACTIVE
                contentDescription = LABEL
                updateTile()
            }
        } catch (e: RuntimeException) {
            Log.w("Shelf", "LibraryTileService.onStartListening: failed", e)
        }
    }

    override fun onClick() {
        super.onClick()
        try {
            if (isLocked) unlockAndRun { open() } else open()
        } catch (e: RuntimeException) {
            Log.w("Shelf", "LibraryTileService.onClick: failed", e)
        }
    }

    private fun open() {
        val i = Intent(this, LibraryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                // API 34+: the Intent form throws for apps targeting 34+; the PendingIntent form is the supported one.
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(i)
            }
        } catch (e: RuntimeException) {
            Log.w("Shelf", "LibraryTileService.open: failed", e)
        }
    }

    private companion object {
        const val LABEL = "App Library"
    }
}
