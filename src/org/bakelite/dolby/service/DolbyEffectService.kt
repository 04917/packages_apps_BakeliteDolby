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
    private var lastAudioMode: Int = AudioManager.MODE_NORMAL

    private val debouncedDeviceChange = Runnable { handleDeviceChange() }
    private val debouncedPostCallReapply = Runnable {
        repository.reapplyAfterRouteChange()
        repository.updateOutputDeviceState()
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            scheduleDeviceChange()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            if (repository.isDeviceStateMemoryEnabled()) {
                removedDevices.forEach { device ->
                    deviceStateManager.saveSnapshot(deviceStateManager.deviceKey(device), repository)
                }
            }
            scheduleDeviceChange()
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            if (configs?.any { it.isActive } == true && !isInCallMode()) {
                repository.reapplyAfterRouteChange()
            }
        }
    }

    private val audioModeListener = AudioManager.OnModeChangedListener { mode ->
        val wasInCall = lastAudioMode == AudioManager.MODE_IN_CALL ||
            lastAudioMode == AudioManager.MODE_IN_COMMUNICATION
        lastAudioMode = mode
        if (wasInCall && mode == AudioManager.MODE_NORMAL) {
            handler.removeCallbacks(debouncedPostCallReapply)
            handler.postDelayed(debouncedPostCallReapply, POST_CALL_REAPPLY_DELAY_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = DolbyRepository.getInstance(this)
        deviceStateManager = DeviceStateManager(this)
        lastAudioMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)

        val currentDevice = getCurrentOutputDevice()
        previousActiveDevice = currentDevice
        if (currentDevice != null && repository.isDeviceStateMemoryEnabled()) {
            val restored = deviceStateManager.restoreSnapshot(
                deviceStateManager.deviceKey(currentDevice),
                repository,
            )
            if (!restored) repository.reapplyAfterRouteChange()
        } else {
            repository.reapplyAfterRouteChange()
        }
        repository.updateOutputDeviceState()

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler)
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
        try {
            audioManager.addOnModeChangedListener(mainExecutor, audioModeListener)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to register audio mode listener", e)
        }
        Log.d(TAG, "DolbyEffectService started")
    }

    private fun isInCallMode(): Boolean {
        val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun scheduleDeviceChange() {
        handler.removeCallbacks(debouncedDeviceChange)
        handler.postDelayed(debouncedDeviceChange, DEVICE_CHANGE_DEBOUNCE_MS)
    }

    private fun handleDeviceChange() {
        val newDevice = getCurrentOutputDevice()
        val oldDevice = previousActiveDevice

        if (oldDevice != null && repository.isDeviceStateMemoryEnabled()) {
            deviceStateManager.saveSnapshot(deviceStateManager.deviceKey(oldDevice), repository)
        }

        if (!isInCallMode()) {
            if (newDevice != null && repository.isDeviceStateMemoryEnabled()) {
                val restored = deviceStateManager.restoreSnapshot(
                    deviceStateManager.deviceKey(newDevice),
                    repository,
                )
                if (!restored) repository.reapplyAfterRouteChange()
            } else {
                repository.reapplyAfterRouteChange()
            }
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
        repository.reapplyAfterRouteChange()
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
        try {
            audioManager.removeOnModeChangedListener(audioModeListener)
        } catch (_: Exception) {
        }
        handler.removeCallbacksAndMessages(null)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "DolbyEffectService"
        private const val DEVICE_CHANGE_DEBOUNCE_MS = 150L
        private const val POST_CALL_REAPPLY_DELAY_MS = 350L

        private val ATTRIBUTES_MEDIA = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        fun start(context: Context) {
            context.startService(Intent(context, DolbyEffectService::class.java))
        }
    }
}
