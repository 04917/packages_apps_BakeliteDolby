/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.audio

import android.media.audiofx.AudioEffect
import org.bakelite.dolby.DolbyConstants

/**
 * Auto-detects the available Dolby AudioEffect implementation on the device so the app works
 * seamlessly across MediaTek and Qualcomm ROMs:
 * 1. Standard Dolby DMS / CPDP (`9d4921da-8225-4f29-aefa-39537a04bcaa`)
 * 2. Samsung native DAX3 SW (`6ab06da4-c516-4611-8166-452799218539`) + DynamicsProcessing 20-band EQ
 */
object DolbyBackendFactory {
    private const val TAG = "DolbyBackendFactory"

    fun create(
        priority: Int,
        audioSession: Int,
        stereoWideningConfig: Boolean,
        volumeLevelerConfig: Boolean,
    ): DolbyAudioBackend? {
        val descriptors = try {
            AudioEffect.queryEffects().orEmpty()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "queryEffects() failed: ${e.message}")
            emptyArray()
        }

        val hasDms = descriptors.any {
            it.uuid == DolbyAudioEffect.EFFECT_TYPE_DAP || it.type == DolbyAudioEffect.EFFECT_TYPE_DAP
        }
        val hasSamsungDax3 = descriptors.any {
            it.uuid == SamsungDax3Backend.EFFECT_UUID_SAMSUNG_SWDAP ||
                it.type == SamsungDax3Backend.EFFECT_TYPE_SAMSUNG_DAP
        }

        DolbyConstants.dlog(
            TAG,
            "Probed effects (${descriptors.size}): hasDms=$hasDms, hasSamsungDax3=$hasSamsungDax3",
        )

        if (hasDms) {
            tryCreateDms(priority, audioSession, stereoWideningConfig, volumeLevelerConfig)
                ?.let { return it }
        }
        if (hasSamsungDax3) {
            tryCreateSamsungDax3(priority, audioSession)?.let { return it }
        }

        // Fallback direct instantiation in case descriptors were filtered by policy.
        if (!hasDms) {
            tryCreateDms(priority, audioSession, stereoWideningConfig, volumeLevelerConfig)
                ?.let { return it }
        }
        if (!hasSamsungDax3) {
            tryCreateSamsungDax3(priority, audioSession)?.let { return it }
        }

        return null
    }

    private fun tryCreateDms(
        priority: Int,
        audioSession: Int,
        stereoWideningConfig: Boolean,
        volumeLevelerConfig: Boolean,
    ): DolbyAudioBackend? = try {
        DolbyAudioEffect(
            priority = priority,
            audioSession = audioSession,
            stereoWideningConfig = stereoWideningConfig,
            volumeLevelerConfig = volumeLevelerConfig,
        )
    } catch (e: Exception) {
        DolbyConstants.dlog(TAG, "DMS backend unavailable: ${e.message}")
        null
    }

    private fun tryCreateSamsungDax3(
        priority: Int,
        audioSession: Int,
    ): DolbyAudioBackend? = try {
        SamsungDax3Backend(priority = priority, audioSession = audioSession)
    } catch (e: Exception) {
        DolbyConstants.dlog(TAG, "Samsung DAX3 backend unavailable: ${e.message}")
        null
    }
}
