/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.audio

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import org.bakelite.dolby.DolbyConstants
import org.bakelite.dolby.DolbyConstants.DsParam
import org.bakelite.dolby.domain.models.DolbyBackendType
import org.bakelite.dolby.domain.models.DolbyCapabilities
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Native backend for Samsung MediaTek/Exynos stock DAX3 SW (`libswdap.so`, `DAX3_S_3.9.0.0_r2`).
 *
 * Stock Samsung `libswdap.so` uses Samsung's direct `EffectContext` parameter IDs rather than
 * OnePlus/Xiaomi CPDP DMS parameters:
 * - `0` (`EFFECT_PARAM_PROFILE`): 4-byte profile ID (`0=Dynamic, 1=Movie, 2=Music, 3=Voice, 4=Game`)
 * - `1` (`EFFECT_PARAM_STEREO_WIDENING_DISTANCE`): 4-byte distance in `4..64`
 * - `19` (`EFFECT_PARAM_ENABLE`): 4-byte bool (`0` / `1`)
 * - `21` (`EFFECT_PARAM_CONTENT_PROC_ENABLE`): 4-byte bool (`0` / `1`)
 * - `29` (`EFFECT_PARAM_DAX_VERSION`): ASCII version string (e.g. `DAX3_S_3.9.0.0_r2`)
 *
 * Because Samsung's stock `libswdap.so` delegates graphic equalization to One UI SoundAlive,
 * this backend pairs `libswdap.so` with an AOSP 20-band [DynamicsProcessing] PreEQ + protective
 * Limiter on session 0 so all 10/15/20-band EQ curves and Bass/Mid/Treble controls work natively.
 */
class SamsungDax3Backend(
    priority: Int,
    audioSession: Int,
) : DolbyAudioBackend {

    private class NativeDax3Effect(priority: Int, audioSession: Int) : AudioEffect(
        EFFECT_TYPE_SAMSUNG_DAP,
        EFFECT_UUID_SAMSUNG_SWDAP,
        priority,
        audioSession,
    ) {
        fun setIntParameter(paramId: Int, value: Int): Int {
            val paramBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(paramId).array()
            val valueBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
            return setParameter(paramBuf, valueBuf)
        }

        fun getIntParameter(paramId: Int): Int? {
            val paramBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(paramId).array()
            val valueBuf = ByteArray(4)
            val status = getParameter(paramBuf, valueBuf)
            if (status < 0) return null
            return ByteBuffer.wrap(valueBuf).order(ByteOrder.LITTLE_ENDIAN).int
        }

        fun getVersionString(): String {
            val paramBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(EFFECT_PARAM_DAX_VERSION).array()
            val valueBuf = ByteArray(32)
            val status = getParameter(paramBuf, valueBuf)
            if (status <= 0) return DEFAULT_VERSION
            val nulIdx = valueBuf.indexOf(0.toByte()).let { if (it < 0) status.coerceAtMost(valueBuf.size) else it }
            return String(valueBuf, 0, nulIdx, Charsets.US_ASCII).trim().ifEmpty { DEFAULT_VERSION }
        }
    }

    private val daxEffect = NativeDax3Effect(priority, audioSession)
    private var eqEffect: DynamicsProcessing? = createCompanionEq(priority, audioSession)

    private var cachedEnabled: Boolean = false
    private var cachedUiProfile: Int = 0
    private val profileGains = mutableMapOf<Int, IntArray>()
    private val profileStereoWidening = mutableMapOf<Int, Int>()

    override val capabilities: DolbyCapabilities

    init {
        val version = try {
            daxEffect.getVersionString()
        } catch (_: Exception) {
            DEFAULT_VERSION
        }
        cachedEnabled = try {
            (daxEffect.getIntParameter(EFFECT_PARAM_ENABLE) ?: 0) == 1
        } catch (_: Exception) {
            false
        }
        cachedUiProfile = try {
            nativeToUiProfile(daxEffect.getIntParameter(EFFECT_PARAM_PROFILE) ?: 0)
        } catch (_: Exception) {
            0
        }
        capabilities = DolbyCapabilities(
            backendType = DolbyBackendType.SAMSUNG_DAX3,
            engineVersion = version,
            supportedProfileIds = SUPPORTED_UI_PROFILES,
            supportsEqualizer = eqEffect != null,
            supportsIeq = false,
            supportsVolumeLeveler = false,
            supportsDialogueEnhancer = false,
            supportsVirtualizers = false,
            supportsStereoWidening = true,
        )
        DolbyConstants.dlog(
            TAG,
            "Initialized Samsung DAX3 backend: version=$version eq=${eqEffect != null}",
        )
    }

    override var dsOn: Boolean
        get() = try {
            (daxEffect.getIntParameter(EFFECT_PARAM_ENABLE) ?: if (cachedEnabled) 1 else 0) == 1
        } catch (_: Exception) {
            cachedEnabled
        }
        set(value) {
            cachedEnabled = value
            val flag = if (value) 1 else 0
            try {
                daxEffect.setIntParameter(EFFECT_PARAM_ENABLE, flag)
                daxEffect.setIntParameter(EFFECT_PARAM_CONTENT_PROC_ENABLE, flag)
                daxEffect.enabled = value
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error toggling Samsung DAX3: ${e.message}")
            }
            try {
                eqEffect?.enabled = value
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error toggling companion DynamicsProcessing: ${e.message}")
            }
        }

    override var profile: Int
        get() = try {
            val native = daxEffect.getIntParameter(EFFECT_PARAM_PROFILE)
            if (native != null) nativeToUiProfile(native) else cachedUiProfile
        } catch (_: Exception) {
            cachedUiProfile
        }
        set(value) {
            val clampedUi = if (value in SUPPORTED_UI_PROFILES) value else 0
            cachedUiProfile = clampedUi
            val nativeId = uiToNativeProfile(clampedUi)
            try {
                daxEffect.setIntParameter(EFFECT_PARAM_PROFILE, nativeId)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting Samsung DAX3 profile $nativeId: ${e.message}")
            }
            profileGains[clampedUi]?.let { applyEqGains(it) }
            profileStereoWidening[clampedUi]?.let { applyStereoWidening(it) }
        }

    override fun hasControl(): Boolean {
        val daxOk = try {
            daxEffect.hasControl()
        } catch (_: Exception) {
            false
        }
        return daxOk
    }

    override fun release() {
        try {
            daxEffect.release()
        } catch (_: Exception) {
        }
        try {
            eqEffect?.release()
        } catch (_: Exception) {
        }
        eqEffect = null
    }

    override fun resetProfileSpecificSettings(profile: Int) {
        val flat = IntArray(20) { 0 }
        profileGains[profile] = flat
        profileStereoWidening[profile] = DEFAULT_STEREO_WIDENING
        if (profile == cachedUiProfile) {
            applyEqGains(flat)
            applyStereoWidening(DEFAULT_STEREO_WIDENING)
        }
    }

    override fun setDapParameter(param: DsParam, values: IntArray, profile: Int) {
        when (param) {
            DsParam.GEQ_BAND_GAINS -> {
                if (values.size == 20) {
                    val copy = values.copyOf()
                    profileGains[profile] = copy
                    if (profile == cachedUiProfile) {
                        applyEqGains(copy)
                    }
                }
            }

            DsParam.STEREO_WIDENING_AMOUNT -> {
                val amount = (values.firstOrNull() ?: DEFAULT_STEREO_WIDENING).coerceIn(4, 64)
                profileStereoWidening[profile] = amount
                if (profile == cachedUiProfile) {
                    applyStereoWidening(amount)
                }
            }

            else -> {
                // Other CPDP-only params are unsupported on Samsung stock DAX3; no-op safely.
            }
        }
    }

    override fun getDapParameter(param: DsParam, profile: Int): IntArray = when (param) {
        DsParam.GEQ_BAND_GAINS -> profileGains[profile]?.copyOf() ?: IntArray(20) { 0 }
        DsParam.STEREO_WIDENING_AMOUNT -> intArrayOf(
            profileStereoWidening[profile] ?: DEFAULT_STEREO_WIDENING,
        )
        else -> IntArray(param.length) { 0 }
    }

    private fun applyStereoWidening(distance: Int) {
        val clamped = distance.coerceIn(4, 64)
        try {
            daxEffect.setIntParameter(EFFECT_PARAM_STEREO_WIDENING_DISTANCE, clamped)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting stereo widening $clamped: ${e.message}")
        }
    }

    private fun applyEqGains(rawGains: IntArray) {
        val dp = eqEffect ?: return
        try {
            val preEq = DynamicsProcessing.Eq(true, true, BAND_CUTOFF_FREQUENCIES.size)
            for (i in BAND_CUTOFF_FREQUENCIES.indices) {
                val gainDb = (rawGains.getOrElse(i) { 0 }.coerceIn(-150, 150)) / 10f
                val band = DynamicsProcessing.EqBand(true, BAND_CUTOFF_FREQUENCIES[i], gainDb)
                preEq.setBand(i, band)
            }
            dp.setPreEqAllChannelsTo(preEq)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error updating companion DynamicsProcessing EQ: ${e.message}")
        }
    }

    private fun createCompanionEq(priority: Int, audioSession: Int): DynamicsProcessing? = try {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            1, // channelCount
            true, // preEqInUse
            BAND_CUTOFF_FREQUENCIES.size,
            false, // mbcInUse
            0,
            false, // postEqInUse
            0,
            true, // limiterInUse (prevents clipping when boosting EQ/bass)
        ).build()

        DynamicsProcessing(priority, audioSession, config).apply {
            val preEq = DynamicsProcessing.Eq(true, true, BAND_CUTOFF_FREQUENCIES.size)
            for (i in BAND_CUTOFF_FREQUENCIES.indices) {
                preEq.setBand(i, DynamicsProcessing.EqBand(true, BAND_CUTOFF_FREQUENCIES[i], 0f))
            }
            setPreEqAllChannelsTo(preEq)

            val limiter = DynamicsProcessing.Limiter(
                true, // inUse
                true, // enabled
                0, // linkGroup
                2f, // attackTime ms
                60f, // releaseTime ms
                4f, // ratio
                -0.5f, // threshold dB
                0f, // postGain dB
            )
            setLimiterAllChannelsTo(limiter)
            enabled = false
        }
    } catch (e: Exception) {
        DolbyConstants.dlog(TAG, "Companion DynamicsProcessing unavailable: ${e.message}")
        null
    }

    companion object {
        private const val TAG = "SamsungDax3Backend"
        private const val DEFAULT_VERSION = "DAX3_S"
        private const val DEFAULT_STEREO_WIDENING = 32

        val EFFECT_TYPE_SAMSUNG_DAP: UUID = UUID.fromString("46d279d9-9be7-453d-9d7c-ef937f675587")
        val EFFECT_UUID_SAMSUNG_SWDAP: UUID = UUID.fromString("6ab06da4-c516-4611-8166-452799218539")

        private const val EFFECT_PARAM_PROFILE = 0
        private const val EFFECT_PARAM_STEREO_WIDENING_DISTANCE = 1
        private const val EFFECT_PARAM_ENABLE = 19
        private const val EFFECT_PARAM_CONTENT_PROC_ENABLE = 21
        private const val EFFECT_PARAM_DAX_VERSION = 29

        // UI profile IDs supported by Samsung dax-default.xml (Dynamic, Movie, Music, Game, Voice)
        private val SUPPORTED_UI_PROFILES = listOf(0, 1, 2, 3, 4)

        // Upper cutoff frequencies aligned with Dolby's 20-band IEQ/GEQ grid
        private val BAND_CUTOFF_FREQUENCIES = floatArrayOf(
            47f, 141f, 234f, 328f, 469f,
            656f, 844f, 1031f, 1313f, 1688f,
            2250f, 3000f, 3750f, 4688f, 5813f,
            7125f, 9000f, 11250f, 13875f, 19688f,
        )

        /**
         * Maps UI profile ID (`0=Dynamic, 1=Movie, 2=Music, 3=Game, 4=Voice`)
         * to Samsung dax-default.xml native profile ID (`0=Dynamic, 1=Movie, 2=Music, 3=Voice, 4=Game`).
         */
        private fun uiToNativeProfile(uiProfile: Int): Int = when (uiProfile) {
            0 -> 0 // Dynamic
            1 -> 1 // Movie
            2 -> 2 // Music
            3 -> 4 // Game
            4 -> 3 // Voice
            else -> 0
        }

        private fun nativeToUiProfile(nativeProfile: Int): Int = when (nativeProfile) {
            0 -> 0 // Dynamic
            1 -> 1 // Movie
            2 -> 2 // Music
            3 -> 4 // Voice
            4 -> 3 // Game
            else -> 0
        }
    }
}
