/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bakelite.dolby.R
import org.bakelite.dolby.domain.models.DolbyBackendType
import org.bakelite.dolby.domain.models.DolbyUiState
import org.bakelite.dolby.ui.components.ExpressiveActionRow
import org.bakelite.dolby.ui.components.ExpressiveSegmentedSelector
import org.bakelite.dolby.ui.components.ExpressiveSliderRow
import org.bakelite.dolby.ui.components.ExpressiveSwitchRow
import org.bakelite.dolby.ui.components.GroupPosition
import org.bakelite.dolby.ui.components.SectionHeader
import org.bakelite.dolby.ui.theme.DolbyType
import kotlin.math.roundToInt

@Composable
fun TuningScreen(
    uiState: DolbyUiState,
    contentPadding: PaddingValues,
    onBassLevelChange: (Int) -> Unit,
    onBassCurveChange: (Int) -> Unit,
    onMidLevelChange: (Int) -> Unit,
    onTrebleLevelChange: (Int) -> Unit,
    onToggleDeviceMemory: (Boolean) -> Unit,
    onResetCurrentProfile: () -> Unit,
    onResetAllProfiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val profileNames = stringArrayResource(R.array.dolby_profile_entries)
    val bassCurves = stringArrayResource(R.array.dolby_bass_curve_entries).toList()

    val enabled = uiState.settings.enabled
    val currentProfileName = profileNames.getOrElse(uiState.settings.currentProfile) {
        stringResource(R.string.dolby_unknown)
    }
    val ps = uiState.profileSettings

    var showResetProfileDialog by rememberSaveable { mutableStateOf(false) }
    var showResetAllDialog by rememberSaveable { mutableStateOf(false) }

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
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. Tone Shaping (Bass / Mid / Treble)
        item(key = "tone_shaping") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeader(
                    title = stringResource(R.string.section_tone_shaping),
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                ExpressiveSliderRow(
                    title = stringResource(R.string.bass_enhancer_title),
                    summary = stringResource(R.string.bass_enhancer_summary),
                    icon = Icons.Rounded.SpeakerGroup,
                    value = ps.bassLevel.toFloat(),
                    valueRange = 0f..100f,
                    valueLabel = "${ps.bassLevel}%",
                    enabled = enabled,
                    position = GroupPosition.TOP,
                    onValueChange = { onBassLevelChange(it.roundToInt()) },
                    footer = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.bass_curve_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ExpressiveSegmentedSelector(
                                options = bassCurves,
                                selectedIndex = ps.bassCurve.coerceIn(0, bassCurves.lastIndex),
                                enabled = enabled,
                                onSelect = onBassCurveChange,
                            )
                        }
                    },
                )

                ExpressiveSliderRow(
                    title = stringResource(R.string.mid_enhancer_title),
                    summary = stringResource(R.string.mid_enhancer_summary),
                    icon = Icons.Rounded.GraphicEq,
                    value = ps.midLevel.toFloat(),
                    valueRange = 0f..100f,
                    valueLabel = "${ps.midLevel}%",
                    enabled = enabled,
                    position = GroupPosition.MIDDLE,
                    onValueChange = { onMidLevelChange(it.roundToInt()) },
                )

                ExpressiveSliderRow(
                    title = stringResource(R.string.treble_enhancer_title),
                    summary = stringResource(R.string.treble_enhancer_summary),
                    icon = Icons.Rounded.Tune,
                    value = ps.trebleLevel.toFloat(),
                    valueRange = 0f..100f,
                    valueLabel = "${ps.trebleLevel}%",
                    enabled = enabled,
                    position = GroupPosition.BOTTOM,
                    onValueChange = { onTrebleLevelChange(it.roundToInt()) },
                )
            }
        }

        // 2. Device Behavior
        item(key = "behavior_section") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeader(
                    title = stringResource(R.string.section_behavior),
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                ExpressiveSwitchRow(
                    title = stringResource(R.string.device_memory_title),
                    summary = stringResource(R.string.device_memory_summary),
                    icon = Icons.Rounded.DevicesOther,
                    checked = uiState.settings.deviceStateMemoryEnabled,
                    enabled = true,
                    position = GroupPosition.TOP,
                    onCheckedChange = onToggleDeviceMemory,
                )

                val engineSummary = when (uiState.capabilities.backendType) {
                    DolbyBackendType.DOLBY_DMS -> stringResource(
                        R.string.engine_backend_dms,
                        uiState.capabilities.engineVersion.ifBlank { "DAX3 DMS" },
                    )
                    DolbyBackendType.SAMSUNG_DAX3 -> stringResource(
                        R.string.engine_backend_samsung_dax3,
                        uiState.capabilities.engineVersion.ifBlank { "DAX3_S" },
                    )
                    DolbyBackendType.UNAVAILABLE -> stringResource(R.string.engine_backend_unavailable)
                }

                ExpressiveActionRow(
                    title = stringResource(R.string.engine_backend_title),
                    summary = engineSummary,
                    icon = Icons.Rounded.Memory,
                    position = GroupPosition.BOTTOM,
                    enabled = true,
                    onClick = {},
                    trailing = {},
                )
            }
        }

        // 3. Reset Actions
        item(key = "reset_section") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeader(
                    title = stringResource(R.string.section_reset),
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                ExpressiveActionRow(
                    title = stringResource(R.string.reset_profile_title),
                    summary = stringResource(R.string.reset_profile_summary, currentProfileName),
                    icon = Icons.Rounded.Restore,
                    position = GroupPosition.TOP,
                    onClick = { showResetProfileDialog = true },
                )

                ExpressiveActionRow(
                    title = stringResource(R.string.reset_all_title),
                    summary = stringResource(R.string.reset_all_summary),
                    icon = Icons.Rounded.RestartAlt,
                    position = GroupPosition.BOTTOM,
                    destructive = true,
                    onClick = { showResetAllDialog = true },
                )
            }
        }
    }

    if (showResetProfileDialog) {
        AlertDialog(
            onDismissRequest = { showResetProfileDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.dialog_reset_profile_title, currentProfileName),
                    style = DolbyType.TitleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_reset_profile_body, currentProfileName),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetProfileDialog = false
                        onResetCurrentProfile()
                    },
                ) {
                    Text(stringResource(R.string.action_reset_profile))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetProfileDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.dialog_reset_all_title),
                    style = DolbyType.TitleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_reset_all_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetAllDialog = false
                        onResetAllProfiles()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.action_reset_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
