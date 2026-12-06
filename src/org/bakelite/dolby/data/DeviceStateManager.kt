/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.data

import android.content.Context
import android.media.AudioDeviceInfo
import org.bakelite.dolby.DolbyConstants

class DeviceStateManager(context: Context) {

    private val prefs = context.getSharedPreferences(
        DolbyConstants.PREF_FILE_DEVICE_STATES,
        Context.MODE_PRIVATE,
    )

    fun deviceKey(device: AudioDeviceInfo): String {
        val address = device.address.orEmpty().trim()
        return if (address.isNotEmpty()) {
            "type_${device.type}_addr_$address"
        } else {
            "type_${device.type}"
        }
    }

    fun saveSnapshot(key: String, repository: DolbyRepository) {
        val enabled = repository.getDolbyEnabled()
        val profile = repository.getCurrentProfile()
        prefs.edit()
            .putBoolean("${key}_exists", true)
            .putBoolean("${key}_enabled", enabled)
            .putInt("${key}_profile", profile)
            .apply()
        DolbyConstants.dlog(TAG, "Saved snapshot for $key: enabled=$enabled, profile=$profile")
    }

    fun restoreSnapshot(key: String, repository: DolbyRepository): Boolean {
        if (!prefs.getBoolean("${key}_exists", false)) {
            return false
        }
        val enabled = prefs.getBoolean("${key}_enabled", false)
        val profile = prefs.getInt("${key}_profile", 0)
        repository.setDolbyEnabled(enabled)
        if (enabled) {
            repository.setCurrentProfile(profile)
        }
        DolbyConstants.dlog(TAG, "Restored snapshot for $key: enabled=$enabled, profile=$profile")
        return true
    }

    companion object {
        private const val TAG = "DeviceStateManager"
    }
}
