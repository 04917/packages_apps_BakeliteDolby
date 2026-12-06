/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.domain.models

import androidx.compose.runtime.Immutable

enum class DolbyBackendType {
    DOLBY_DMS,
    SAMSUNG_DAX3,
    UNAVAILABLE,
}

@Immutable
data class DolbyCapabilities(
    val backendType: DolbyBackendType = DolbyBackendType.UNAVAILABLE,
    val engineVersion: String = "",
    val supportedProfileIds: List<Int> = listOf(0, 1, 2, 3, 4, 5, 6),
    val supportsEqualizer: Boolean = true,
    val supportsIeq: Boolean = true,
    val supportsVolumeLeveler: Boolean = true,
    val supportsDialogueEnhancer: Boolean = true,
    val supportsVirtualizers: Boolean = true,
    val supportsStereoWidening: Boolean = true,
)

enum class BandMode(val value: String, val bandCount: Int) {
    TEN_BAND("10", 10),
    FIFTEEN_BAND("15", 15),
    TWENTY_BAND("20", 20);

    companion object {
        fun fromValue(value: String?): BandMode =
            entries.firstOrNull { it.value == value } ?: TEN_BAND
    }
}

enum class AudioOutputType {
    SPEAKER,
    HEADPHONES,
    BLUETOOTH,
    USB,
}

@Immutable
data class BandGain(
    val frequency: Int,
    val gain: Int, // -150..150 representing -15.0 dB..+15.0 dB
) {
    val gainDb: Float get() = gain / 10f

    fun formattedFrequency(): String = when {
        frequency >= 1000 -> {
            val khz = frequency / 1000f
            if (frequency % 1000 == 0) "${frequency / 1000}k" else String.format("%.1fk", khz)
        }
        else -> "$frequency"
    }

    fun formattedFrequencyFull(): String = when {
        frequency >= 1000 -> {
            val khz = frequency / 1000f
            if (frequency % 1000 == 0) "${frequency / 1000} kHz" else String.format("%.1f kHz", khz)
        }
        else -> "$frequency Hz"
    }
}

@Immutable
data class EqualizerPreset(
    val name: String,
    val bandGains: List<BandGain>,
    val isUserDefined: Boolean = false,
    val bandMode: BandMode = BandMode.TEN_BAND,
)

@Immutable
data class DolbySettings(
    val enabled: Boolean = false,
    val currentProfile: Int = 0,
    val deviceStateMemoryEnabled: Boolean = false,
)

@Immutable
data class ProfileSettings(
    val profile: Int = 0,
    val presetName: String = "",
    val ieqPreset: Int = 0,
    val headphoneVirtualizer: Boolean = false,
    val speakerVirtualizer: Boolean = false,
    val stereoWideningAmount: Int = 32,
    val dialogueEnhancerEnabled: Boolean = false,
    val dialogueEnhancerAmount: Int = 6,
    val bassEnhancerEnabled: Boolean = false,
    val bassLevel: Int = 0,
    val bassCurve: Int = 0,
    val midEnhancerEnabled: Boolean = false,
    val midLevel: Int = 0,
    val trebleEnhancerEnabled: Boolean = false,
    val trebleLevel: Int = 0,
    val volumeLevelerEnabled: Boolean = false,
)

@Immutable
data class DolbyUiState(
    val isAvailable: Boolean = true,
    val capabilities: DolbyCapabilities = DolbyCapabilities(),
    val settings: DolbySettings = DolbySettings(),
    val profileSettings: ProfileSettings = ProfileSettings(),
    val outputType: AudioOutputType = AudioOutputType.SPEAKER,
    val outputDeviceName: String = "",
    val stereoWideningSupported: Boolean = true,
    val volumeLevelerSupported: Boolean = true,
    val previewGains: List<BandGain> = emptyList(),
)

@Immutable
data class EqualizerUiState(
    val profile: Int = 0,
    val bandMode: BandMode = BandMode.TEN_BAND,
    val bandGains: List<BandGain> = emptyList(),
    val currentPresetName: String = "",
    val builtInPresets: List<EqualizerPreset> = emptyList(),
    val userPresets: List<EqualizerPreset> = emptyList(),
    val isDolbyEnabled: Boolean = false,
)

sealed interface DolbyUiEvent {
    data class ShowMessage(
        val message: String,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null,
    ) : DolbyUiEvent
}
