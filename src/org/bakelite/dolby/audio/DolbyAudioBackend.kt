/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.audio

import org.bakelite.dolby.DolbyConstants.DsParam
import org.bakelite.dolby.domain.models.DolbyCapabilities

/**
 * Common control interface across supported Dolby AudioEffect backends:
 * - Standard Dolby DMS/CPDP (9d4921da-8225-4f29-aefa-39537a04bcaa)
 * - Samsung native DAX3 SW (6ab06da4-c516-4611-8166-452799218539) + DynamicsProcessing EQ
 */
interface DolbyAudioBackend {
    val capabilities: DolbyCapabilities

    var dsOn: Boolean
    var profile: Int

    fun hasControl(): Boolean
    fun release()

    fun resetProfileSpecificSettings(profile: Int = this.profile)

    fun setDapParameter(param: DsParam, values: IntArray, profile: Int = this.profile)
    fun setDapParameter(param: DsParam, enable: Boolean, profile: Int = this.profile) =
        setDapParameter(param, intArrayOf(if (enable) 1 else 0), profile)

    fun setDapParameter(param: DsParam, value: Int, profile: Int = this.profile) =
        setDapParameter(param, intArrayOf(value), profile)

    fun getDapParameter(param: DsParam, profile: Int = this.profile): IntArray
    fun getDapParameterBool(param: DsParam, profile: Int = this.profile): Boolean =
        getDapParameter(param, profile).firstOrNull() == 1

    fun getDapParameterInt(param: DsParam, profile: Int = this.profile): Int =
        getDapParameter(param, profile).firstOrNull() ?: 0
}
