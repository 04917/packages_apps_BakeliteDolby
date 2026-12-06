/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.bakelite.dolby.R
import org.bakelite.dolby.data.DolbyRepository

class DolbyTileService : TileService() {

    private val repository by lazy { DolbyRepository.getInstance(applicationContext) }

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val enabled = repository.getDolbyEnabled()
        repository.setDolbyEnabled(!enabled)
        updateTile()
    }

    private fun updateTile() {
        qsTile?.apply {
            val enabled = repository.getDolbyEnabled()
            state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            subtitle = if (enabled) {
                repository.getProfileDisplayName(repository.getCurrentProfile())
            } else {
                getString(R.string.dolby_off)
            }
            updateTile()
        }
    }
}
