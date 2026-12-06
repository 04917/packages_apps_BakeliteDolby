/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bakelite.dolby.R
import org.bakelite.dolby.domain.models.BandGain
import org.bakelite.dolby.domain.models.BandMode
import org.bakelite.dolby.domain.models.EqualizerPreset
import org.bakelite.dolby.domain.models.EqualizerUiState
import org.bakelite.dolby.ui.components.ExpressiveSegmentedSelector
import org.bakelite.dolby.ui.components.GroupPosition
import org.bakelite.dolby.ui.components.InteractiveFrequencyCurve
import org.bakelite.dolby.ui.components.SectionHeader
import org.bakelite.dolby.ui.components.formatGainDb
import org.bakelite.dolby.ui.components.groupItemShape
import org.bakelite.dolby.ui.theme.DolbyCorners
import org.bakelite.dolby.ui.theme.DolbyType
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(
    uiState: EqualizerUiState,
    contentPadding: PaddingValues,
    onSelectBandMode: (BandMode) -> Unit,
    onBandGainChange: (index: Int, newGain: Int) -> Unit,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onSavePreset: (String) -> String?, // returns inline error string if invalid, null if saved
    onDeletePreset: (EqualizerPreset) -> Unit,
    onFlatten: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = uiState.isDolbyEnabled
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }

    val bandModeLabels = listOf(
        stringResource(R.string.eq_band_mode_10),
        stringResource(R.string.eq_band_mode_15),
        stringResource(R.string.eq_band_mode_20),
    )
    val bandModes = BandMode.entries
    val selectedModeIndex = bandModes.indexOf(uiState.bandMode).coerceAtLeast(0)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .consumeWindowInsets(contentPadding),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Band Mode Connected Button Group
        item(key = "band_mode") {
            ExpressiveSegmentedSelector(
                options = bandModeLabels,
                selectedIndex = selectedModeIndex,
                enabled = enabled,
                onSelect = { idx -> onSelectBandMode(bandModes[idx]) },
            )
        }

        // 2. Interactive Frequency Curve
        item(key = "eq_curve") {
            InteractiveFrequencyCurve(
                bandGains = uiState.bandGains,
                enabled = enabled,
                onBandGainChange = onBandGainChange,
            )
        }

        // 3. Action Buttons (Save preset + Flatten)
        item(key = "eq_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(
                    onClick = { showSaveDialog = true },
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.eq_save_preset))
                }

                OutlinedButton(
                    onClick = onFlatten,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HorizontalRule,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.eq_flatten))
                }
            }
        }

        // 4. Presets Carousel (User presets first, then built-in presets)
        item(key = "eq_presets") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(
                    title = stringResource(R.string.eq_presets_title),
                    trailing = {
                        Text(
                            text = uiState.currentPresetName,
                            style = DolbyType.LabelMediumTabular,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )

                val allPresets = remember(uiState.userPresets, uiState.builtInPresets) {
                    uiState.userPresets + uiState.builtInPresets
                }

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = allPresets,
                        key = { "${if (it.isUserDefined) "u" else "b"}_${it.name}" },
                    ) { preset ->
                        val selected = preset.name == uiState.currentPresetName
                        val deleteCd = stringResource(R.string.eq_delete_preset_cd, preset.name)
                        FilterChip(
                            selected = selected,
                            enabled = enabled,
                            onClick = { onSelectPreset(preset) },
                            label = {
                                Text(
                                    text = preset.name,
                                    style = if (selected) {
                                        DolbyType.LabelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    },
                                )
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            trailingIcon = if (preset.isUserDefined) {
                                {
                                    IconButton(
                                        onClick = { onDeletePreset(preset) },
                                        enabled = enabled,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = deleteCd,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        // 5. Accessible Individual Band Faders
        item(key = "bands_header") {
            SectionHeader(title = stringResource(R.string.section_equalizer))
        }

        itemsIndexed(
            items = uiState.bandGains,
            key = { index, bg -> "${uiState.bandMode.value}_${index}_${bg.frequency}" },
        ) { index, bandGain ->
            val position = when {
                uiState.bandGains.size == 1 -> GroupPosition.SINGLE
                index == 0 -> GroupPosition.TOP
                index == uiState.bandGains.lastIndex -> GroupPosition.BOTTOM
                else -> GroupPosition.MIDDLE
            }
            BandSliderRow(
                bandGain = bandGain,
                enabled = enabled,
                position = position,
                onGainChange = { newGain -> onBandGainChange(index, newGain) },
                onResetBand = { onBandGainChange(index, 0) },
                modifier = Modifier.padding(
                    bottom = if (index < uiState.bandGains.lastIndex) 0.dp else 4.dp,
                ),
            )
        }
    }

    if (showSaveDialog) {
        SavePresetDialog(
            onDismiss = { showSaveDialog = false },
            onSubmit = { name ->
                val error = onSavePreset(name)
                if (error == null) {
                    showSaveDialog = false
                }
                error
            },
        )
    }
}

@Composable
private fun BandSliderRow(
    bandGain: BandGain,
    enabled: Boolean,
    position: GroupPosition,
    onGainChange: (Int) -> Unit,
    onResetBand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val resetCd = stringResource(R.string.eq_reset_band_cd, bandGain.formattedFrequencyFull())

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.52f),
        shape = groupItemShape(position),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = bandGain.formattedFrequencyFull(),
                style = DolbyType.LabelMediumTabular,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(64.dp),
            )

            Slider(
                value = bandGain.gain.toFloat(),
                onValueChange = { onGainChange(it.roundToInt().coerceIn(-150, 150)) },
                valueRange = -150f..150f,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )

            val isBoostedOrCut = bandGain.gain != 0
            Surface(
                shape = RoundedCornerShape(DolbyCorners.Small),
                color = if (isBoostedOrCut) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (isBoostedOrCut) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .width(68.dp)
                    .clip(RoundedCornerShape(DolbyCorners.Small))
                    .clickable(
                        enabled = enabled && isBoostedOrCut,
                        role = Role.Button,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onResetBand()
                        },
                    )
                    .semantics { contentDescription = resetCd },
            ) {
                Text(
                    text = formatGainDb(bandGain.gain),
                    style = DolbyType.LabelMediumTabular,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SavePresetDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> String?,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var errorText by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.eq_save_preset),
                style = DolbyType.TitleLargeEmphasized,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (errorText != null) errorText = null
                    },
                    label = { Text(stringResource(R.string.eq_preset_name_label)) },
                    placeholder = { Text(stringResource(R.string.eq_preset_name_placeholder)) },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val err = onSubmit(name.trim())
                    if (err != null) {
                        errorText = err
                    }
                },
            ) {
                Text(stringResource(R.string.eq_save_preset))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
