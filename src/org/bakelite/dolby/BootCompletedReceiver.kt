/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import org.bakelite.dolby.service.DolbyEffectService

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED -> {
                try {
                    DolbyEffectService.start(context)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start DolbyEffectService on boot", e)
                }
            }
        }
    }

    companion object {
        private const val TAG = "BakeliteDolby-Boot"
    }
}
