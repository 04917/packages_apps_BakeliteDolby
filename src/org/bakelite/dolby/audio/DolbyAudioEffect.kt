/*
 * Copyright (C) 2023-2024 Paranoid Android
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.audio

import android.media.audiofx.AudioEffect
import org.bakelite.dolby.DolbyConstants
import org.bakelite.dolby.DolbyConstants.DsParam
import org.bakelite.dolby.domain.models.DolbyBackendType
import org.bakelite.dolby.domain.models.DolbyCapabilities
import java.util.UUID

class DolbyAudioEffect(
    priority: Int,
    audioSession: Int,
    stereoWideningConfig: Boolean = true,
    volumeLevelerConfig: Boolean = true,
) : AudioEffect(
    EFFECT_TYPE_NULL,
    EFFECT_TYPE_DAP,
    priority,
    audioSession,
), DolbyAudioBackend {

    override val capabilities: DolbyCapabilities = DolbyCapabilities(
        backendType = DolbyBackendType.DOLBY_DMS,
        engineVersion = runCatching { descriptor?.name.orEmpty() }.getOrDefault("")
            .ifBlank { "DAX3 DMS" },
        supportedProfileIds = listOf(0, 1, 2, 3, 4, 5, 6),
        supportsEqualizer = true,
        supportsIeq = true,
        supportsVolumeLeveler = volumeLevelerConfig,
        supportsDialogueEnhancer = true,
        supportsVirtualizers = true,
        supportsStereoWidening = stereoWideningConfig,
    )

    override var dsOn: Boolean
        get() = getIntParam(EFFECT_PARAM_ENABLE) == 1
        set(value) {
            setIntParam(EFFECT_PARAM_ENABLE, if (value) 1 else 0)
            enabled = value
        }

    override var profile: Int
        get() = getIntParam(EFFECT_PARAM_PROFILE)
        set(value) {
            setIntParam(EFFECT_PARAM_PROFILE, value)
        }

    private fun setIntParam(param: Int, value: Int) {
        DolbyConstants.dlog(TAG, "setIntParam($param, $value)")
        val buf = ByteArray(12)
        int32ToByteArray(param, buf, 0)
        int32ToByteArray(1, buf, 4)
        int32ToByteArray(value, buf, 8)
        checkStatus(setParameter(EFFECT_PARAM_CPDP_VALUES, buf))
    }

    private fun getIntParam(param: Int): Int {
        val buf = ByteArray(12)
        int32ToByteArray(param, buf, 0)
        checkStatus(getParameter(EFFECT_PARAM_CPDP_VALUES + param, buf))
        return byteArrayToInt32(buf).also {
            DolbyConstants.dlog(TAG, "getIntParam($param): $it")
        }
    }

    override fun resetProfileSpecificSettings(profile: Int) {
        DolbyConstants.dlog(TAG, "resetProfileSpecificSettings: profile=$profile")
        setIntParam(EFFECT_PARAM_RESET_PROFILE_SETTINGS, profile)
    }

    override fun setDapParameter(param: DsParam, values: IntArray, profile: Int) {
        DolbyConstants.dlog(TAG, "setDapParameter: profile=$profile param=$param")
        val length = values.size
        val buf = ByteArray((length + 4) * 4)
        int32ToByteArray(EFFECT_PARAM_SET_PROFILE_PARAMETER, buf, 0)
        int32ToByteArray(length + 1, buf, 4)
        int32ToByteArray(profile, buf, 8)
        int32ToByteArray(param.id, buf, 12)
        int32ArrayToByteArray(values, buf, 16)
        checkStatus(setParameter(EFFECT_PARAM_CPDP_VALUES, buf))
    }

    override fun getDapParameter(param: DsParam, profile: Int): IntArray {
        DolbyConstants.dlog(TAG, "getDapParameter: profile=$profile param=$param")
        val length = param.length
        val buf = ByteArray((length + 2) * 4)
        val p = (param.id shl 16) + (profile shl 8) + EFFECT_PARAM_GET_PROFILE_PARAMETER
        checkStatus(getParameter(p, buf))
        return byteArrayToInt32Array(buf, length)
    }

    companion object {
        private const val TAG = "DolbyAudioEffect"
        val EFFECT_TYPE_DAP: UUID = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa")

        private const val EFFECT_PARAM_ENABLE = 0
        private const val EFFECT_PARAM_CPDP_VALUES = 5
        private const val EFFECT_PARAM_PROFILE = 0xA000000
        private const val EFFECT_PARAM_SET_PROFILE_PARAMETER = 0x1000000
        private const val EFFECT_PARAM_GET_PROFILE_PARAMETER = 0x1000005
        private const val EFFECT_PARAM_RESET_PROFILE_SETTINGS = 0xC000000

        private fun int32ToByteArray(value: Int, dst: ByteArray, index: Int) {
            var idx = index
            dst[idx++] = (value and 0xff).toByte()
            dst[idx++] = ((value ushr 8) and 0xff).toByte()
            dst[idx++] = ((value ushr 16) and 0xff).toByte()
            dst[idx] = ((value ushr 24) and 0xff).toByte()
        }

        private fun byteArrayToInt32(ba: ByteArray): Int =
            ((ba[3].toInt() and 0xff) shl 24) or
                ((ba[2].toInt() and 0xff) shl 16) or
                ((ba[1].toInt() and 0xff) shl 8) or
                (ba[0].toInt() and 0xff)

        private fun int32ArrayToByteArray(src: IntArray, dst: ByteArray, index: Int) {
            var idx = index
            for (x in src) {
                dst[idx++] = (x and 0xff).toByte()
                dst[idx++] = ((x ushr 8) and 0xff).toByte()
                dst[idx++] = ((x ushr 16) and 0xff).toByte()
                dst[idx++] = ((x ushr 24) and 0xff).toByte()
            }
        }

        private fun byteArrayToInt32Array(ba: ByteArray, dstLength: Int): IntArray {
            val srcLength = ba.size shr 2
            val dst = IntArray(dstLength.coerceAtMost(srcLength))
            for (i in dst.indices) {
                dst[i] = ((ba[i * 4 + 3].toInt() and 0xff) shl 24) or
                    ((ba[i * 4 + 2].toInt() and 0xff) shl 16) or
                    ((ba[i * 4 + 1].toInt() and 0xff) shl 8) or
                    (ba[i * 4].toInt() and 0xff)
            }
            return dst
        }
    }
}
