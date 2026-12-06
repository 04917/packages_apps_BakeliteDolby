/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import org.bakelite.dolby.data.DeviceStateManager
import org.bakelite.dolby.data.DolbyRepository

class DolbyEffectService : Service() {

    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var repository: DolbyRepository
    private lateinit var deviceStateManager: DeviceStateManager
    private var previousActiveDevice: AudioDeviceInfo? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            handleDeviceChange()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            if (repository.isDeviceStateMemoryEnabled()) {
                removedDevices.forEach { device ->
                    deviceStateManager.saveSnapshot(deviceStateManager.deviceKey(device), repository)
                }
            }
            handleDeviceChange()
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            if (configs?.any { it.isActive } == true) {
                repository.applySavedState()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = DolbyRepository.getInstance(this)
        deviceStateManager = DeviceStateManager(this)

        val currentDevice = getCurrentOutputDevice()
        previousActiveDevice = currentDevice
        if (currentDevice != null && repository.isDeviceStateMemoryEnabled()) {
            val restored = deviceStateManager.restoreSnapshot(
                deviceStateManager.deviceKey(currentDevice),
                repository,
            )
            if (!restored) repository.applySavedState()
        } else {
            repository.applySavedState()
        }
        repository.updateOutputDeviceState()

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler)
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
        Log.d(TAG, "DolbyEffectService started")
    }

    private fun handleDeviceChange() {
        val newDevice = getCurrentOutputDevice()
        val oldDevice = previousActiveDevice

        if (oldDevice != null && repository.isDeviceStateMemoryEnabled()) {
            deviceStateManager.saveSnapshot(deviceStateManager.deviceKey(oldDevice), repository)
        }

        if (newDevice != null && repository.isDeviceStateMemoryEnabled()) {
            val restored = deviceStateManager.restoreSnapshot(
                deviceStateManager.deviceKey(newDevice),
                repository,
            )
            if (!restored) repository.applySavedState()
        } else {
            repository.applySavedState()
        }

        previousActiveDevice = newDevice
        repository.updateOutputDeviceState()
    }

    private fun getCurrentOutputDevice(): AudioDeviceInfo? {
        val routed = try {
            audioManager.getDevicesForAttributes(ATTRIBUTES_MEDIA).firstOrNull()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query active media route", e)
            null
        } ?: return null

        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val routedAddr = routed.address.orEmpty()
        return outputs.firstOrNull {
            it.isSink && it.type == routed.type && (routedAddr.isEmpty() || it.address == routedAddr)
        } ?: outputs.firstOrNull { it.isSink && it.type == routed.type }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        repository.applySavedState()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        if (repository.isDeviceStateMemoryEnabled()) {
            previousActiveDevice?.let { device ->
                deviceStateManager.saveSnapshot(deviceStateManager.deviceKey(device), repository)
            }
        }
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        handler.removeCallbacksAndMessages(null)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "DolbyEffectService"

        private val ATTRIBUTES_MEDIA = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        fun start(context: Context) {
            context.startService(Intent(context, DolbyEffectService::class.java))
        }
    }
}
