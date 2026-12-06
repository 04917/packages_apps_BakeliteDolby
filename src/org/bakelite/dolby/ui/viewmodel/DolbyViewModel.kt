/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.bakelite.dolby.R
import org.bakelite.dolby.data.DolbyRepository
import org.bakelite.dolby.domain.models.BandMode
import org.bakelite.dolby.domain.models.DolbySettings
import org.bakelite.dolby.domain.models.DolbyUiEvent
import org.bakelite.dolby.domain.models.DolbyUiState

class DolbyViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = DolbyRepository.getInstance(appContext)

    private val _uiState = MutableStateFlow(buildSnapshot())
    val uiState: StateFlow<DolbyUiState> = _uiState.asStateFlow()

    private val _uiEvent = MutableSharedFlow<DolbyUiEvent>(
        replay = 0,
        extraBufferCapacity = 1,
    )
    val uiEvent: SharedFlow<DolbyUiEvent> = _uiEvent.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.isAvailable,
                repository.capabilities,
                repository.outputType,
                repository.outputDeviceName,
                repository.stateVersion,
            ) { _, _, _, _, _ -> Unit }.collect {
                refresh()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = buildSnapshot()
        }
    }

    fun updateOutputDeviceState() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateOutputDeviceState()
            _uiState.value = buildSnapshot()
        }
    }

    fun retryEngine() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.reconnect()
            _uiState.value = buildSnapshot()
        }
    }

    fun setDolbyEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setDolbyEnabled(enabled)
        }
    }

    fun setProfile(profile: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setCurrentProfile(profile)
        }
    }

    fun setIeqPreset(preset: Int) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setIeqPreset(profile, preset)
        }
    }

    fun setVolumeLeveler(enabled: Boolean) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setVolumeLevelerEnabled(profile, enabled)
        }
    }

    fun setDialogueEnhancer(enabled: Boolean) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setDialogueEnhancerEnabled(profile, enabled)
        }
    }

    fun setDialogueAmount(amount: Int) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setDialogueEnhancerAmount(profile, amount)
        }
    }

    fun setSpeakerVirtualizer(enabled: Boolean) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setSpeakerVirtualizerEnabled(profile, enabled)
        }
    }

    fun setHeadphoneVirtualizer(enabled: Boolean) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setHeadphoneVirtualizerEnabled(profile, enabled)
        }
    }

    fun setStereoWidening(amount: Int) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setStereoWideningAmount(profile, amount)
        }
    }

    fun setBassLevel(level: Int) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setBassLevel(profile, level)
        }
    }

    fun setBassCurve(curve: Int) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setBassCurve(profile, curve)
        }
    }

    fun setMidLevel(level: Int) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setMidLevel(profile, level)
        }
    }

    fun setTrebleLevel(level: Int) {
        val profile = _uiState.value.settings.currentProfile
        viewModelScope.launch(Dispatchers.IO) {
            repository.setTrebleLevel(profile, level)
        }
    }

    fun setDeviceStateMemory(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setDeviceStateMemoryEnabled(enabled)
        }
    }

    fun resetCurrentProfile() {
        val profile = _uiState.value.settings.currentProfile
        val profileName = repository.getProfileDisplayName(profile)
        viewModelScope.launch(Dispatchers.IO) {
            repository.resetProfile(profile)
            _uiEvent.tryEmit(
                DolbyUiEvent.ShowMessage(
                    message = appContext.getString(R.string.snackbar_profile_reset, profileName),
                ),
            )
        }
    }

    fun resetAllProfiles() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.resetAllProfiles()
            _uiEvent.tryEmit(
                DolbyUiEvent.ShowMessage(
                    message = appContext.getString(R.string.snackbar_all_reset),
                ),
            )
        }
    }

    private fun buildSnapshot(): DolbyUiState {
        val profile = repository.getCurrentProfile()
        val caps = repository.capabilities.value
        return DolbyUiState(
            isAvailable = repository.isAvailable.value,
            capabilities = caps,
            settings = DolbySettings(
                enabled = repository.getDolbyEnabled(),
                currentProfile = profile,
                deviceStateMemoryEnabled = repository.isDeviceStateMemoryEnabled(),
            ),
            profileSettings = repository.getProfileSettings(profile),
            outputType = repository.outputType.value,
            outputDeviceName = repository.outputDeviceName.value,
            stereoWideningSupported = caps.supportsStereoWidening,
            volumeLevelerSupported = caps.supportsVolumeLeveler,
            previewGains = repository.getEqualizerGains(profile, BandMode.TEN_BAND),
        )
    }
}
