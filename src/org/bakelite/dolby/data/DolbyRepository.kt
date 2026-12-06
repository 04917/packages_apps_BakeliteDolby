/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.data

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.bakelite.dolby.DolbyConstants
import org.bakelite.dolby.DolbyConstants.DsParam
import org.bakelite.dolby.R
import org.bakelite.dolby.audio.DolbyAudioBackend
import org.bakelite.dolby.audio.DolbyBackendFactory
import org.bakelite.dolby.domain.models.AudioOutputType
import org.bakelite.dolby.domain.models.BandGain
import org.bakelite.dolby.domain.models.BandMode
import org.bakelite.dolby.domain.models.DolbyCapabilities
import org.bakelite.dolby.domain.models.EqualizerPreset
import org.bakelite.dolby.domain.models.ProfileSettings
import kotlin.math.abs

class DolbyRepository private constructor(private val context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val defaultPrefs = context.getSharedPreferences(
        DolbyConstants.PREF_FILE_DEFAULT,
        Context.MODE_PRIVATE,
    )
    private val presetsPrefs = context.getSharedPreferences(
        DolbyConstants.PREF_FILE_PRESETS,
        Context.MODE_PRIVATE,
    )

    private val stereoWideningConfig: Boolean =
        context.resources.getBoolean(R.bool.dolby_stereo_widening_supported)
    private val volumeLevelerConfig: Boolean =
        context.resources.getBoolean(R.bool.dolby_volume_leveler_supported)

    private val effectLock = Any()
    private var dolbyEffect: DolbyAudioBackend? = createDolbyEffectOrNull()

    private val _isAvailable = MutableStateFlow(dolbyEffect != null)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _capabilities = MutableStateFlow(dolbyEffect?.capabilities ?: DolbyCapabilities())
    val capabilities: StateFlow<DolbyCapabilities> = _capabilities.asStateFlow()

    private val _outputType = MutableStateFlow(AudioOutputType.SPEAKER)
    val outputType: StateFlow<AudioOutputType> = _outputType.asStateFlow()

    private val _outputDeviceName = MutableStateFlow("")
    val outputDeviceName: StateFlow<String> = _outputDeviceName.asStateFlow()

    private val _stateVersion = MutableStateFlow(0L)
    val stateVersion: StateFlow<Long> = _stateVersion.asStateFlow()

    val stereoWideningSupported: Boolean
        get() = _capabilities.value.supportsStereoWidening
    val volumeLevelerSupported: Boolean
        get() = _capabilities.value.supportsVolumeLeveler

    private var cachedUserPresets: List<EqualizerPreset>? = null
    private val presetCacheLock = Any()

    init {
        updateOutputDeviceState()
    }

    private fun createDolbyEffectOrNull(): DolbyAudioBackend? =
        DolbyBackendFactory.create(
            priority = EFFECT_PRIORITY,
            audioSession = 0,
            stereoWideningConfig = stereoWideningConfig,
            volumeLevelerConfig = volumeLevelerConfig,
        )

    private fun notifyStateChanged() {
        _stateVersion.value = _stateVersion.value + 1
    }

    fun reconnect(): Boolean = synchronized(effectLock) {
        try {
            dolbyEffect?.release()
        } catch (_: Exception) {
        }
        dolbyEffect = createDolbyEffectOrNull()
        val available = dolbyEffect != null
        _isAvailable.value = available
        _capabilities.value = dolbyEffect?.capabilities ?: DolbyCapabilities()
        if (available) {
            applySavedState()
        }
        notifyStateChanged()
        available
    }

    private fun ensureEffect(): DolbyAudioBackend? = synchronized(effectLock) {
        val current = dolbyEffect
        if (current != null) {
            try {
                if (current.hasControl()) {
                    _isAvailable.value = true
                    _capabilities.value = current.capabilities
                    return current
                }
                DolbyConstants.dlog(TAG, "Lost AudioEffect control, recreating")
                current.release()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error checking AudioEffect control: ${e.message}")
            }
        }
        val recreated = createDolbyEffectOrNull()
        dolbyEffect = recreated
        _isAvailable.value = recreated != null
        _capabilities.value = recreated?.capabilities ?: DolbyCapabilities()
        if (recreated != null) {
            restoreSavedProfileIfNeeded(recreated)
        }
        recreated
    }

    private fun readSavedProfile(): Int? =
        defaultPrefs.getString(DolbyConstants.PREF_PROFILE, null)?.toIntOrNull()

    private fun restoreSavedProfileIfNeeded(effect: DolbyAudioBackend) {
        val savedProfile = readSavedProfile() ?: return
        val effectiveProfile = if (savedProfile in effect.capabilities.supportedProfileIds) {
            savedProfile
        } else {
            0
        }
        try {
            if (effect.profile != effectiveProfile) {
                effect.profile = effectiveProfile
            }
            restoreProfilePreset(effect, effectiveProfile)
            applyProfileSettings(effect, effectiveProfile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Failed restoring profile $effectiveProfile: ${e.message}")
        }
    }

    private fun applyProfileSettings(effect: DolbyAudioBackend, profile: Int) {
        val prefs = getProfilePrefs(profile)
        val caps = effect.capabilities
        try {
            if (caps.supportsIeq) {
                val ieqPreset = prefs.getString(DolbyConstants.PREF_IEQ, "0")?.toIntOrNull() ?: 0
                effect.setDapParameter(DsParam.IEQ_PRESET, ieqPreset, profile)
            }

            if (caps.supportsVirtualizers) {
                val hpVirtualizer = prefs.getBoolean(DolbyConstants.PREF_HP_VIRTUALIZER, false)
                effect.setDapParameter(DsParam.HEADPHONE_VIRTUALIZER, hpVirtualizer, profile)

                val spkVirtualizer = prefs.getBoolean(DolbyConstants.PREF_SPK_VIRTUALIZER, false)
                effect.setDapParameter(DsParam.SPEAKER_VIRTUALIZER, spkVirtualizer, profile)
            }

            if (caps.supportsStereoWidening) {
                val stereoWidening = prefs.getInt(DolbyConstants.PREF_STEREO_WIDENING, 32)
                effect.setDapParameter(DsParam.STEREO_WIDENING_AMOUNT, stereoWidening, profile)
            }

            if (caps.supportsDialogueEnhancer) {
                val dialogueEnabled = prefs.getBoolean(DolbyConstants.PREF_DIALOGUE, false)
                effect.setDapParameter(DsParam.DIALOGUE_ENHANCER_ENABLE, dialogueEnabled, profile)

                val dialogueAmount = prefs.getInt(DolbyConstants.PREF_DIALOGUE_AMOUNT, 6)
                effect.setDapParameter(DsParam.DIALOGUE_ENHANCER_AMOUNT, dialogueAmount, profile)
            }

            val bassEnabled = prefs.getBoolean(DolbyConstants.PREF_BASS, false)
            effect.setDapParameter(DsParam.BASS_ENHANCER_ENABLE, bassEnabled, profile)

            if (caps.supportsVolumeLeveler) {
                val volumeLeveler = prefs.getBoolean(DolbyConstants.PREF_VOLUME, false)
                effect.setDapParameter(DsParam.VOLUME_LEVELER_ENABLE, volumeLeveler, profile)
            }
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Failed to apply settings for profile $profile: ${e.message}")
        }
    }

    private fun restoreProfilePreset(effect: DolbyAudioBackend, profile: Int) {
        try {
            val savedGains = getProfilePrefs(profile).getString(DolbyConstants.PREF_PRESET, null)
                ?: return
            val gains = savedGains.split(",").mapNotNull { it.trim().toIntOrNull() }.toIntArray()
            if (gains.size == 20) {
                effect.setDapParameter(DsParam.GEQ_BAND_GAINS, gains, profile)
            }
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Failed to restore preset for profile $profile: ${e.message}")
        }
    }

    fun applySavedState() {
        val effect = ensureEffect() ?: return
        try {
            val enabled = defaultPrefs.getBoolean(DolbyConstants.PREF_ENABLE, false)
            effect.dsOn = enabled
            if (enabled) {
                restoreSavedProfileIfNeeded(effect)
            }
            notifyStateChanged()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Failed applying saved state: ${e.message}")
        }
    }

    /**
     * MediaTek audio HALs can reset session-0 effect parameters when transitioning out of
     * voice calls or switching output routes; re-applies state and recreates the effect if lost.
     */
    fun reapplyAfterRouteChange() {
        val mode = try {
            audioManager.mode
        } catch (_: Exception) {
            AudioManager.MODE_NORMAL
        }
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) {
            DolbyConstants.dlog(TAG, "Skipping reapply during active call mode=$mode")
            return
        }
        if (ensureEffect() == null) {
            reconnect()
        } else {
            applySavedState()
        }
    }

    fun updateOutputDeviceState() {
        val device = try {
            audioManager.getDevicesForAttributes(ATTRIBUTES_MEDIA).firstOrNull()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error querying audio device: ${e.message}")
            null
        }
        val (type, name) = when (device?.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST ->
                AudioOutputType.BLUETOOTH to device.productName?.toString().orEmpty()

            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES ->
                AudioOutputType.HEADPHONES to device.productName?.toString().orEmpty()

            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY ->
                AudioOutputType.USB to device.productName?.toString().orEmpty()

            else -> AudioOutputType.SPEAKER to ""
        }
        _outputType.value = type
        _outputDeviceName.value = name
    }

    fun getDolbyEnabled(): Boolean {
        val effect = ensureEffect() ?: return defaultPrefs.getBoolean(DolbyConstants.PREF_ENABLE, false)
        return try {
            effect.dsOn
        } catch (e: Exception) {
            defaultPrefs.getBoolean(DolbyConstants.PREF_ENABLE, false)
        }
    }

    fun setDolbyEnabled(enabled: Boolean) {
        defaultPrefs.edit().putBoolean(DolbyConstants.PREF_ENABLE, enabled).apply()
        val effect = ensureEffect()
        if (effect != null) {
            try {
                effect.dsOn = enabled
                if (enabled) {
                    restoreSavedProfileIfNeeded(effect)
                }
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting Dolby enabled: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun getCurrentProfile(): Int {
        val effect = ensureEffect()
            ?: return readSavedProfile() ?: 0
        return try {
            restoreSavedProfileIfNeeded(effect)
            effect.profile
        } catch (e: Exception) {
            readSavedProfile() ?: 0
        }
    }

    fun setCurrentProfile(profile: Int) {
        defaultPrefs.edit().putString(DolbyConstants.PREF_PROFILE, profile.toString()).apply()
        val effect = ensureEffect()
        if (effect != null) {
            try {
                effect.profile = profile
                restoreProfilePreset(effect, profile)
                applyProfileSettings(effect, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting profile $profile: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun isDeviceStateMemoryEnabled(): Boolean =
        defaultPrefs.getBoolean(DolbyConstants.PREF_DEVICE_STATE_MEMORY, false)

    fun setDeviceStateMemoryEnabled(enabled: Boolean) {
        defaultPrefs.edit().putBoolean(DolbyConstants.PREF_DEVICE_STATE_MEMORY, enabled).apply()
        notifyStateChanged()
    }

    fun getBandMode(): BandMode =
        BandMode.fromValue(defaultPrefs.getString(DolbyConstants.PREF_BAND_MODE, "10"))

    fun setBandMode(mode: BandMode) {
        defaultPrefs.edit().putString(DolbyConstants.PREF_BAND_MODE, mode.value).apply()
        notifyStateChanged()
    }

    fun getProfileSettings(profile: Int): ProfileSettings {
        val prefs = getProfilePrefs(profile)
        return ProfileSettings(
            profile = profile,
            presetName = getPresetName(profile),
            ieqPreset = getIeqPreset(profile),
            headphoneVirtualizer = getHeadphoneVirtualizerEnabled(profile),
            speakerVirtualizer = getSpeakerVirtualizerEnabled(profile),
            stereoWideningAmount = getStereoWideningAmount(profile),
            dialogueEnhancerEnabled = getDialogueEnhancerEnabled(profile),
            dialogueEnhancerAmount = getDialogueEnhancerAmount(profile),
            bassEnhancerEnabled = getBassEnhancerEnabled(profile),
            bassLevel = prefs.getInt(DolbyConstants.PREF_BASS_LEVEL, 0),
            bassCurve = prefs.getInt(DolbyConstants.PREF_BASS_CURVE, 0),
            midEnhancerEnabled = prefs.getBoolean(DolbyConstants.PREF_MID, false),
            midLevel = prefs.getInt(DolbyConstants.PREF_MID_LEVEL, 0),
            trebleEnhancerEnabled = prefs.getBoolean(DolbyConstants.PREF_TREBLE, false),
            trebleLevel = prefs.getInt(DolbyConstants.PREF_TREBLE_LEVEL, 0),
            volumeLevelerEnabled = getVolumeLevelerEnabled(profile),
        )
    }

    fun getBassEnhancerEnabled(profile: Int): Boolean {
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_BASS, false)
        return try {
            effect.getDapParameterBool(DsParam.BASS_ENHANCER_ENABLE, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_BASS, false)
        }
    }

    fun setBassEnhancerEnabled(profile: Int, enabled: Boolean) {
        getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_BASS, enabled).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.BASS_ENHANCER_ENABLE, enabled, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting bass enhancer: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun setBassCurve(profile: Int, curve: Int) {
        val prefs = getProfilePrefs(profile)
        val previousCurve = prefs.getInt(DolbyConstants.PREF_BASS_CURVE, 0)
        val level = prefs.getInt(DolbyConstants.PREF_BASS_LEVEL, 0)
        if (previousCurve == curve) return

        prefs.edit().putInt(DolbyConstants.PREF_BASS_CURVE, curve).apply()
        if (level > 0) {
            val currentGains = readRawGains(profile)
            val modified = currentGains.copyOf()
            applyBassCurve(modified, level, previousCurve, -1)
            applyBassCurve(modified, level, curve, 1)
            writeRawGains(profile, modified)
        }
        notifyStateChanged()
    }

    fun setBassLevel(profile: Int, level: Int) {
        val clamped = level.coerceIn(0, 100)
        val prefs = getProfilePrefs(profile)
        val previousLevel = prefs.getInt(DolbyConstants.PREF_BASS_LEVEL, 0)
        val curve = prefs.getInt(DolbyConstants.PREF_BASS_CURVE, 0)

        prefs.edit()
            .putInt(DolbyConstants.PREF_BASS_LEVEL, clamped)
            .putBoolean(DolbyConstants.PREF_BASS, clamped > 0)
            .apply()

        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.BASS_ENHANCER_ENABLE, clamped > 0, profile)
            } catch (_: Exception) {
            }
        }

        val modified = readRawGains(profile).copyOf()
        if (previousLevel > 0) applyBassCurve(modified, previousLevel, curve, -1)
        if (clamped > 0) applyBassCurve(modified, clamped, curve, 1)
        writeRawGains(profile, modified)
        notifyStateChanged()
    }

    fun setMidLevel(profile: Int, level: Int) {
        val clamped = level.coerceIn(0, 100)
        val prefs = getProfilePrefs(profile)
        val previousLevel = prefs.getInt(DolbyConstants.PREF_MID_LEVEL, 0)

        prefs.edit()
            .putInt(DolbyConstants.PREF_MID_LEVEL, clamped)
            .putBoolean(DolbyConstants.PREF_MID, clamped > 0)
            .apply()

        val modified = readRawGains(profile).copyOf()
        if (previousLevel > 0) {
            val delta = (previousLevel * MID_GAIN_MULTIPLIER).toInt()
            for (i in 5..13) modified[i] = (modified[i] - delta).coerceIn(-150, 150)
        }
        if (clamped > 0) {
            val delta = (clamped * MID_GAIN_MULTIPLIER).toInt()
            for (i in 5..13) modified[i] = (modified[i] + delta).coerceIn(-150, 150)
        }
        writeRawGains(profile, modified)
        notifyStateChanged()
    }

    fun setTrebleLevel(profile: Int, level: Int) {
        val clamped = level.coerceIn(0, 100)
        val prefs = getProfilePrefs(profile)
        val previousLevel = prefs.getInt(DolbyConstants.PREF_TREBLE_LEVEL, 0)

        prefs.edit()
            .putInt(DolbyConstants.PREF_TREBLE_LEVEL, clamped)
            .putBoolean(DolbyConstants.PREF_TREBLE, clamped > 0)
            .apply()

        val modified = readRawGains(profile).copyOf()
        if (previousLevel > 0) {
            val delta = (previousLevel * TREBLE_GAIN_MULTIPLIER).toInt()
            for (i in 14..19) modified[i] = (modified[i] - delta).coerceIn(-150, 150)
        }
        if (clamped > 0) {
            val delta = (clamped * TREBLE_GAIN_MULTIPLIER).toInt()
            for (i in 14..19) modified[i] = (modified[i] + delta).coerceIn(-150, 150)
        }
        writeRawGains(profile, modified)
        notifyStateChanged()
    }

    private fun applyBassCurve(gains: IntArray, level: Int, curve: Int, direction: Int) {
        val weights = BASS_CURVES.getOrElse(curve) { BASS_CURVES[0] }
        val baseGain = level * BASS_GAIN_MULTIPLIER
        for (i in weights.indices) {
            if (i >= gains.size) break
            val weighted = (baseGain * weights[i] * direction).toInt()
            gains[i] = (gains[i] + weighted).coerceIn(-150, 150)
        }
    }

    fun getVolumeLevelerEnabled(profile: Int): Boolean {
        if (!volumeLevelerSupported) return false
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_VOLUME, false)
        return try {
            effect.getDapParameterBool(DsParam.VOLUME_LEVELER_ENABLE, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_VOLUME, false)
        }
    }

    fun setVolumeLevelerEnabled(profile: Int, enabled: Boolean) {
        if (!volumeLevelerSupported) return
        getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_VOLUME, enabled).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.VOLUME_LEVELER_ENABLE, enabled, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting volume leveler: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun getIeqPreset(profile: Int): Int {
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getString(DolbyConstants.PREF_IEQ, "0")?.toIntOrNull() ?: 0
        return try {
            effect.getDapParameterInt(DsParam.IEQ_PRESET, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getString(DolbyConstants.PREF_IEQ, "0")?.toIntOrNull() ?: 0
        }
    }

    fun setIeqPreset(profile: Int, preset: Int) {
        getProfilePrefs(profile).edit().putString(DolbyConstants.PREF_IEQ, preset.toString()).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.IEQ_PRESET, preset, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting IEQ preset: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun getHeadphoneVirtualizerEnabled(profile: Int): Boolean {
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_HP_VIRTUALIZER, false)
        return try {
            effect.getDapParameterBool(DsParam.HEADPHONE_VIRTUALIZER, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_HP_VIRTUALIZER, false)
        }
    }

    fun setHeadphoneVirtualizerEnabled(profile: Int, enabled: Boolean) {
        getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_HP_VIRTUALIZER, enabled).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.HEADPHONE_VIRTUALIZER, enabled, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting HP virtualizer: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun getSpeakerVirtualizerEnabled(profile: Int): Boolean {
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_SPK_VIRTUALIZER, false)
        return try {
            effect.getDapParameterBool(DsParam.SPEAKER_VIRTUALIZER, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_SPK_VIRTUALIZER, false)
        }
    }

    fun setSpeakerVirtualizerEnabled(profile: Int, enabled: Boolean) {
        getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_SPK_VIRTUALIZER, enabled).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.SPEAKER_VIRTUALIZER, enabled, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting speaker virtualizer: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun getStereoWideningAmount(profile: Int): Int {
        if (!stereoWideningSupported) return 0
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getInt(DolbyConstants.PREF_STEREO_WIDENING, 32)
        return try {
            effect.getDapParameterInt(DsParam.STEREO_WIDENING_AMOUNT, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getInt(DolbyConstants.PREF_STEREO_WIDENING, 32)
        }
    }

    fun setStereoWideningAmount(profile: Int, amount: Int) {
        if (!stereoWideningSupported) return
        getProfilePrefs(profile).edit().putInt(DolbyConstants.PREF_STEREO_WIDENING, amount).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.STEREO_WIDENING_AMOUNT, amount, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting stereo widening: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun getDialogueEnhancerEnabled(profile: Int): Boolean {
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_DIALOGUE, false)
        return try {
            effect.getDapParameterBool(DsParam.DIALOGUE_ENHANCER_ENABLE, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getBoolean(DolbyConstants.PREF_DIALOGUE, false)
        }
    }

    fun setDialogueEnhancerEnabled(profile: Int, enabled: Boolean) {
        getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_DIALOGUE, enabled).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.DIALOGUE_ENHANCER_ENABLE, enabled, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting dialogue enhancer: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun getDialogueEnhancerAmount(profile: Int): Int {
        val effect = ensureEffect()
            ?: return getProfilePrefs(profile).getInt(DolbyConstants.PREF_DIALOGUE_AMOUNT, 6)
        return try {
            effect.getDapParameterInt(DsParam.DIALOGUE_ENHANCER_AMOUNT, profile)
        } catch (e: Exception) {
            getProfilePrefs(profile).getInt(DolbyConstants.PREF_DIALOGUE_AMOUNT, 6)
        }
    }

    fun setDialogueEnhancerAmount(profile: Int, amount: Int) {
        getProfilePrefs(profile).edit().putInt(DolbyConstants.PREF_DIALOGUE_AMOUNT, amount).apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.DIALOGUE_ENHANCER_AMOUNT, amount, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting dialogue amount: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    private fun readRawGains(profile: Int): IntArray {
        val effect = ensureEffect()
        if (effect != null) {
            try {
                val gains = effect.getDapParameter(DsParam.GEQ_BAND_GAINS, profile)
                if (gains.size == 20) return gains
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error reading GEQ gains: ${e.message}")
            }
        }
        val saved = getProfilePrefs(profile).getString(DolbyConstants.PREF_PRESET, null)
        if (saved != null) {
            val parsed = saved.split(",").mapNotNull { it.trim().toIntOrNull() }.toIntArray()
            if (parsed.size == 20) return parsed
        }
        return IntArray(20) { 0 }
    }

    private fun writeRawGains(profile: Int, gains: IntArray) {
        getProfilePrefs(profile).edit()
            .putString(DolbyConstants.PREF_PRESET, gains.joinToString(","))
            .apply()
        ensureEffect()?.let { effect ->
            try {
                effect.setDapParameter(DsParam.GEQ_BAND_GAINS, gains, profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error writing GEQ gains: ${e.message}")
            }
        }
    }

    fun getEqualizerGains(profile: Int, bandMode: BandMode): List<BandGain> =
        deserializeGains(readRawGains(profile), bandMode)

    fun setEqualizerGains(profile: Int, bandGains: List<BandGain>, bandMode: BandMode) {
        val raw = serializeGains(bandGains, bandMode)
        writeRawGains(profile, raw)
        notifyStateChanged()
    }

    fun getBuiltInPresets(bandMode: BandMode): List<EqualizerPreset> {
        val names = context.resources.getStringArray(R.array.dolby_preset_entries)
        val values = context.resources.getStringArray(R.array.dolby_preset_values)
        return names.indices.mapNotNull { index ->
            val rawStr = values.getOrNull(index) ?: return@mapNotNull null
            val raw = rawStr.split(",").mapNotNull { it.trim().toIntOrNull() }.toIntArray()
            if (raw.size != 20) return@mapNotNull null
            EqualizerPreset(
                name = names[index],
                bandGains = deserializeGains(raw, bandMode),
                isUserDefined = false,
                bandMode = bandMode,
            )
        }
    }

    fun getUserPresets(targetBandMode: BandMode = getBandMode()): List<EqualizerPreset> {
        val rawList = synchronized(presetCacheLock) {
            cachedUserPresets ?: presetsPrefs.all.mapNotNull { (name, value) ->
                val valueStr = value as? String ?: return@mapNotNull null
                parseUserPreset(name, valueStr)
            }.sortedBy { it.name.lowercase() }.also { cachedUserPresets = it }
        }
        return rawList.map { preset ->
            if (preset.bandMode == targetBandMode) {
                preset
            } else {
                val raw20 = serializeGains(preset.bandGains, preset.bandMode)
                preset.copy(
                    bandGains = deserializeGains(raw20, targetBandMode),
                    bandMode = targetBandMode,
                )
            }
        }
    }

    private fun parseUserPreset(name: String, valueStr: String): EqualizerPreset? = try {
        val parts = valueStr.split("|")
        val mode = if (parts.size >= 2) BandMode.fromValue(parts[1]) else BandMode.TEN_BAND
        val raw = parts[0].split(",").mapNotNull { it.trim().toIntOrNull() }.toIntArray()
        if (raw.size != 20) null else EqualizerPreset(
            name = name,
            bandGains = deserializeGains(raw, mode),
            isUserDefined = true,
            bandMode = mode,
        )
    } catch (e: Exception) {
        DolbyConstants.dlog(TAG, "Error parsing user preset $name: ${e.message}")
        null
    }

    fun addUserPreset(name: String, bandGains: List<BandGain>, bandMode: BandMode) {
        val gains = serializeGains(bandGains, bandMode).joinToString(",")
        presetsPrefs.edit().putString(name, "$gains|${bandMode.value}").apply()
        synchronized(presetCacheLock) { cachedUserPresets = null }
        notifyStateChanged()
    }

    fun deleteUserPreset(name: String): EqualizerPreset? {
        val existing = presetsPrefs.getString(name, null)?.let { parseUserPreset(name, it) }
        presetsPrefs.edit().remove(name).apply()
        synchronized(presetCacheLock) { cachedUserPresets = null }
        notifyStateChanged()
        return existing
    }

    fun getPresetName(profile: Int): String {
        val rawGains = readRawGains(profile)
        val currentTenBand = rawGains.filterIndexed { idx, _ -> idx % 2 == 0 }

        val presetValues = context.resources.getStringArray(R.array.dolby_preset_values)
        val presetNames = context.resources.getStringArray(R.array.dolby_preset_entries)
        presetValues.forEachIndexed { index, value ->
            val candidate = parseToTenBand(value)
            if (gainsMatch(candidate, currentTenBand)) {
                return presetNames[index]
            }
        }

        presetsPrefs.all.forEach { (name, value) ->
            val rawPart = value.toString().substringBefore("|")
            val candidate = parseToTenBand(rawPart)
            if (gainsMatch(candidate, currentTenBand)) {
                return name
            }
        }

        return context.getString(R.string.dolby_preset_custom)
    }

    private fun parseToTenBand(gainsStr: String): List<Int> {
        val parsed = gainsStr.split(",").mapNotNull { it.trim().toIntOrNull() }
        return when (parsed.size) {
            20 -> parsed.filterIndexed { idx, _ -> idx % 2 == 0 }
            else -> parsed
        }
    }

    private fun gainsMatch(a: List<Int>, b: List<Int>): Boolean =
        a.size == b.size && a.zip(b).all { (x, y) -> abs(x - y) <= 1 }

    fun resetProfile(profile: Int) {
        context.deleteSharedPreferences("profile_$profile")
        ensureEffect()?.let { effect ->
            try {
                effect.resetProfileSpecificSettings(profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error resetting profile $profile: ${e.message}")
            }
        }
        notifyStateChanged()
    }

    fun resetAllProfiles() {
        val profileIds = context.resources.getStringArray(R.array.dolby_profile_values)
            .mapNotNull { it.toIntOrNull() }
        profileIds.forEach { resetProfile(it) }
        setCurrentProfile(0)
    }

    fun getProfileDisplayName(profile: Int): String {
        val entries = context.resources.getStringArray(R.array.dolby_profile_entries)
        val values = context.resources.getStringArray(R.array.dolby_profile_values)
        val index = values.indexOf(profile.toString())
        return if (index in entries.indices) entries[index] else context.getString(R.string.dolby_unknown)
    }

    private fun getProfilePrefs(profile: Int): SharedPreferences =
        context.getSharedPreferences("profile_$profile", Context.MODE_PRIVATE)

    private fun deserializeGains(gains: IntArray, bandMode: BandMode): List<BandGain> {
        val frequencies = when (bandMode) {
            BandMode.TEN_BAND -> BAND_FREQUENCIES_10
            BandMode.FIFTEEN_BAND -> BAND_FREQUENCIES_15
            BandMode.TWENTY_BAND -> BAND_FREQUENCIES_20
        }
        val indices = when (bandMode) {
            BandMode.TEN_BAND -> TEN_BAND_INDICES
            BandMode.FIFTEEN_BAND -> FIFTEEN_BAND_INDICES
            BandMode.TWENTY_BAND -> (0..19).toList()
        }
        return frequencies.mapIndexed { idx, freq ->
            val targetIdx = indices.getOrElse(idx) { idx }
            BandGain(frequency = freq, gain = gains.getOrElse(targetIdx) { 0 }.coerceIn(-150, 150))
        }
    }

    private fun serializeGains(bandGains: List<BandGain>, bandMode: BandMode): IntArray {
        val result = IntArray(20) { 0 }
        when (bandMode) {
            BandMode.TEN_BAND -> {
                TEN_BAND_INDICES.forEachIndexed { idx, target ->
                    if (idx < bandGains.size && target < 20) {
                        result[target] = bandGains[idx].gain.coerceIn(-150, 150)
                    }
                }
                for (i in 0 until 18 step 2) {
                    result[i + 1] = (result[i] + result[i + 2]) / 2
                }
                result[19] = result[18]
            }

            BandMode.FIFTEEN_BAND -> {
                FIFTEEN_BAND_INDICES.forEachIndexed { idx, target ->
                    if (idx < bandGains.size && target < 20) {
                        result[target] = bandGains[idx].gain.coerceIn(-150, 150)
                    }
                }
                for (idx in 0..19) {
                    if (idx in FIFTEEN_BAND_INDICES) continue
                    val prev = FIFTEEN_BAND_INDICES.lastOrNull { it < idx } ?: 0
                    val next = FIFTEEN_BAND_INDICES.firstOrNull { it > idx } ?: 19
                    result[idx] = if (prev < idx && next > idx) {
                        val ratio = (idx - prev).toFloat() / (next - prev)
                        (result[prev] + ratio * (result[next] - result[prev])).toInt()
                    } else {
                        result[prev]
                    }
                }
            }

            BandMode.TWENTY_BAND -> {
                bandGains.forEachIndexed { idx, bg ->
                    if (idx < 20) result[idx] = bg.gain.coerceIn(-150, 150)
                }
            }
        }
        return result
    }

    companion object {
        private const val TAG = "DolbyRepository"
        private const val EFFECT_PRIORITY = 100

        private const val BASS_GAIN_MULTIPLIER = 1.4f
        private const val MID_GAIN_MULTIPLIER = 1.3f
        private const val TREBLE_GAIN_MULTIPLIER = 1.5f

        private val ATTRIBUTES_MEDIA = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()

        val BAND_FREQUENCIES_10 = listOf(32, 64, 125, 250, 500, 1000, 2250, 5000, 10000, 19688)
        val BAND_FREQUENCIES_15 = listOf(
            32, 47, 94, 141, 234, 469, 844, 1313, 2250, 3750, 5813, 9000, 11250, 13875, 19688,
        )
        val BAND_FREQUENCIES_20 = listOf(
            32, 47, 141, 234, 328, 469, 656, 844, 1031, 1313,
            1688, 2250, 3000, 3750, 4688, 5813, 7125, 9000, 11250, 19688,
        )

        private val TEN_BAND_INDICES = listOf(0, 2, 4, 6, 8, 10, 12, 14, 16, 18)
        private val FIFTEEN_BAND_INDICES = listOf(0, 1, 2, 3, 4, 5, 6, 8, 11, 12, 14, 15, 17, 18, 19)

        private val BASS_CURVES = listOf(
            floatArrayOf(
                1.00f, 1.00f, 0.95f, 0.90f, 0.80f, 0.70f, 0.55f, 0.40f, 0.25f, 0.15f,
                0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f,
            ),
            floatArrayOf(
                1.20f, 1.15f, 1.05f, 0.90f, 0.70f, 0.55f, 0.40f, 0.25f, 0.10f, 0.05f,
                0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f,
            ),
            floatArrayOf(
                0.90f, 0.95f, 1.00f, 1.00f, 0.90f, 0.75f, 0.60f, 0.45f, 0.30f, 0.20f,
                0.10f, 0.05f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f,
            ),
        )

        @Volatile
        private var instance: DolbyRepository? = null

        fun getInstance(context: Context): DolbyRepository =
            instance ?: synchronized(this) {
                instance ?: DolbyRepository(context.applicationContext).also { instance = it }
            }
    }
}
