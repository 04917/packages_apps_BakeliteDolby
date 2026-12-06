/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.ui

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.bakelite.dolby.service.DolbyEffectService
import org.bakelite.dolby.ui.screens.DolbyApp
import org.bakelite.dolby.ui.theme.BakeliteDolbyTheme
import org.bakelite.dolby.ui.viewmodel.DolbyViewModel
import org.bakelite.dolby.ui.viewmodel.EqualizerViewModel

class DolbyActivity : ComponentActivity() {

    private val dolbyViewModel: DolbyViewModel by viewModels()
    private val equalizerViewModel: EqualizerViewModel by viewModels()

    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isCallbackRegistered = false

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            dolbyViewModel.updateOutputDeviceState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            dolbyViewModel.updateOutputDeviceState()
        }
    }

    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            if (!isCallbackRegistered) {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
                isCallbackRegistered = true
            }
            dolbyViewModel.updateOutputDeviceState()
        }

        override fun onStop(owner: LifecycleOwner) {
            if (isCallbackRegistered) {
                audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
                isCallbackRegistered = false
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false

        lifecycle.addObserver(lifecycleObserver)
        DolbyEffectService.start(this)

        setContent {
            BakeliteDolbyTheme {
                DolbyApp(
                    dolbyViewModel = dolbyViewModel,
                    equalizerViewModel = equalizerViewModel,
                )
            }
        }
    }
}
