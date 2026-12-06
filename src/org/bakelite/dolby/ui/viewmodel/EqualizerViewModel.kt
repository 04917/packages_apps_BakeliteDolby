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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bakelite.dolby.R
import org.bakelite.dolby.data.DolbyRepository
import org.bakelite.dolby.domain.models.BandMode
import org.bakelite.dolby.domain.models.DolbyUiEvent
import org.bakelite.dolby.domain.models.EqualizerPreset
import org.bakelite.dolby.domain.models.EqualizerUiState

class EqualizerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = DolbyRepository.getInstance(appContext)

    private val _uiState = MutableStateFlow(buildSnapshot())
    val uiState: StateFlow<EqualizerUiState> = _uiState.asStateFlow()

    private val _uiEvent = MutableSharedFlow<DolbyUiEvent>(
        replay = 0,
        extraBufferCapacity = 1,
    )
    val uiEvent: SharedFlow<DolbyUiEvent> = _uiEvent.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.stateVersion.collect {
                reloadFromRepository()
            }
        }
    }

    private fun reloadFromRepository() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = buildSnapshot()
        }
    }

    fun setBandMode(mode: BandMode) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setBandMode(mode)
        }
    }

    fun updateBandGain(index: Int, newGain: Int) {
        val current = _uiState.value
        if (index !in current.bandGains.indices) return
        val clamped = newGain.coerceIn(-150, 150)
        val updated = current.bandGains.toMutableList().apply {
            this[index] = this[index].copy(gain = clamped)
        }
        // Optimistic immediate UI update for 90Hz drag smoothness
        _uiState.update { state ->
            state.copy(
                bandGains = updated,
                currentPresetName = appContext.getString(R.string.dolby_preset_custom),
            )
        }
        val profile = current.profile
        val mode = current.bandMode
        viewModelScope.launch(Dispatchers.IO) {
            repository.setEqualizerGains(profile, updated, mode)
        }
    }

    fun selectPreset(preset: EqualizerPreset) {
        val current = _uiState.value
        _uiState.update { state ->
            state.copy(
                bandGains = preset.bandGains,
                currentPresetName = preset.name,
            )
        }
        val profile = current.profile
        val mode = current.bandMode
        viewModelScope.launch(Dispatchers.IO) {
            repository.setEqualizerGains(profile, preset.bandGains, mode)
        }
    }

    fun saveCustomPreset(rawName: String): String? {
        val name = rawName.trim()
        if (name.isEmpty()) {
            return appContext.getString(R.string.eq_preset_name_empty_error)
        }
        val current = _uiState.value
        val existingNames = (current.builtInPresets + current.userPresets).map { it.name.lowercase() }
        if (name.lowercase() in existingNames) {
            return appContext.getString(R.string.eq_preset_name_duplicate_error)
        }

        val gains = current.bandGains
        val mode = current.bandMode
        viewModelScope.launch(Dispatchers.IO) {
            repository.addUserPreset(name, gains, mode)
            _uiEvent.tryEmit(
                DolbyUiEvent.ShowMessage(
                    message = appContext.getString(R.string.eq_preset_saved, name),
                ),
            )
        }
        return null
    }

    fun deleteCustomPreset(preset: EqualizerPreset) {
        if (!preset.isUserDefined) return
        viewModelScope.launch(Dispatchers.IO) {
            val removed = repository.deleteUserPreset(preset.name)
            _uiEvent.tryEmit(
                DolbyUiEvent.ShowMessage(
                    message = appContext.getString(R.string.eq_preset_deleted, preset.name),
                    actionLabel = appContext.getString(R.string.action_undo),
                    onAction = {
                        if (removed != null) {
                            viewModelScope.launch(Dispatchers.IO) {
                                repository.addUserPreset(
                                    removed.name,
                                    removed.bandGains,
                                    removed.bandMode,
                                )
                            }
                        }
                    },
                ),
            )
        }
    }

    fun flatten() {
        val current = _uiState.value
        val flat = current.bandGains.map { it.copy(gain = 0) }
        _uiState.update { state ->
            state.copy(
                bandGains = flat,
                currentPresetName = appContext.getString(R.string.dolby_preset_default),
            )
        }
        val profile = current.profile
        val mode = current.bandMode
        viewModelScope.launch(Dispatchers.IO) {
            repository.setEqualizerGains(profile, flat, mode)
            _uiEvent.tryEmit(
                DolbyUiEvent.ShowMessage(
                    message = appContext.getString(R.string.eq_flattened),
                ),
            )
        }
    }

    private fun buildSnapshot(): EqualizerUiState {
        val profile = repository.getCurrentProfile()
        val bandMode = repository.getBandMode()
        return EqualizerUiState(
            profile = profile,
            bandMode = bandMode,
            bandGains = repository.getEqualizerGains(profile, bandMode),
            currentPresetName = repository.getPresetName(profile),
            builtInPresets = repository.getBuiltInPresets(bandMode),
            userPresets = repository.getUserPresets(bandMode),
            isDolbyEnabled = repository.getDolbyEnabled(),
        )
    }
}
