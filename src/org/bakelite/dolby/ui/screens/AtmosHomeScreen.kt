/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.bakelite.dolby.R
import org.bakelite.dolby.domain.models.DolbyUiState
import org.bakelite.dolby.ui.components.AtmosHeroCard
import org.bakelite.dolby.ui.components.ExpressiveActionRow
import org.bakelite.dolby.ui.components.ExpressiveSegmentedSelector
import org.bakelite.dolby.ui.components.ExpressiveSliderRow
import org.bakelite.dolby.ui.components.ExpressiveSwitchRow
import org.bakelite.dolby.ui.components.GroupPosition
import org.bakelite.dolby.ui.components.MiniFrequencySparkline
import org.bakelite.dolby.ui.components.SectionHeader
import org.bakelite.dolby.ui.components.UnavailableBanner
import org.bakelite.dolby.ui.components.groupItemShape
import org.bakelite.dolby.ui.theme.DolbyCorners
import org.bakelite.dolby.ui.theme.DolbyMotion
import org.bakelite.dolby.ui.theme.DolbyType
import kotlin.math.roundToInt

private data class ProfileMeta(
    val id: Int,
    val icon: ImageVector,
    val descRes: Int,
)

private val ProfileMetas = listOf(
    ProfileMeta(0, Icons.Rounded.AutoAwesome, R.string.dolby_profile_dynamic_desc),
    ProfileMeta(1, Icons.Rounded.Movie, R.string.dolby_profile_video_desc),
    ProfileMeta(2, Icons.Rounded.MusicNote, R.string.dolby_profile_music_desc),
    ProfileMeta(3, Icons.Rounded.SportsEsports, R.string.dolby_profile_game_desc),
    ProfileMeta(4, Icons.Rounded.Work, R.string.dolby_profile_work_desc),
    ProfileMeta(5, Icons.Rounded.Weekend, R.string.dolby_profile_casual_desc),
    ProfileMeta(6, Icons.Rounded.Nightlight, R.string.dolby_profile_mood_desc),
)

@Composable
fun AtmosHomeScreen(
    uiState: DolbyUiState,
    contentPadding: PaddingValues,
    onRetryEngine: () -> Unit,
    onToggleDolby: (Boolean) -> Unit,
    onSelectProfile: (Int) -> Unit,
    onOpenEqualizer: () -> Unit,
    onSelectIeq: (Int) -> Unit,
    onToggleVolumeLeveler: (Boolean) -> Unit,
    onToggleDialogueEnhancer: (Boolean) -> Unit,
    onDialogueAmountChange: (Int) -> Unit,
    onToggleSpeakerVirtualizer: (Boolean) -> Unit,
    onToggleHeadphoneVirtualizer: (Boolean) -> Unit,
    onStereoWideningChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val profileNames = stringArrayResource(R.array.dolby_profile_entries)
    val ieqNames = stringArrayResource(R.array.dolby_ieq_entries).toList()
    val stereoMin = integerResource(R.integer.stereo_widening_min)
    val stereoMax = integerResource(R.integer.stereo_widening_max)
    val dialogueMin = integerResource(R.integer.dialogue_enhancer_min)
    val dialogueMax = integerResource(R.integer.dialogue_enhancer_max)

    val enabled = uiState.settings.enabled
    val caps = uiState.capabilities
    val visibleProfiles = ProfileMetas.filter { it.id in caps.supportedProfileIds }
        .ifEmpty { ProfileMetas }
    val currentProfile = uiState.settings.currentProfile
    val currentProfileName = profileNames.getOrElse(currentProfile) {
        stringResource(R.string.dolby_unknown)
    }
    val currentProfileDescRes = ProfileMetas.getOrNull(currentProfile)?.descRes
        ?: R.string.dolby_profile_dynamic_desc
    val ps = uiState.profileSettings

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
        if (!uiState.isAvailable) {
            item(key = "unavailable_banner") {
                UnavailableBanner(onRetry = onRetryEngine)
            }
        }

        // 1. Hero Master Toggle Card
        item(key = "hero_card") {
            AtmosHeroCard(
                enabled = enabled,
                profileName = currentProfileName,
                outputType = uiState.outputType,
                outputDeviceName = uiState.outputDeviceName,
                onToggle = onToggleDolby,
            )
        }

        // 2. Sound Profile Selector
        item(key = "profiles_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(title = stringResource(R.string.section_profiles))

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        items = visibleProfiles,
                        key = { _, meta -> meta.id },
                    ) { _, meta ->
                        val label = profileNames.getOrElse(meta.id) { "" }
                        ProfilePillCard(
                            label = label,
                            icon = meta.icon,
                            selected = currentProfile == meta.id,
                            enabled = enabled,
                            onClick = { onSelectProfile(meta.id) },
                        )
                    }
                }

                Text(
                    text = stringResource(currentProfileDescRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }

        // 3. Equalizer & Intelligent EQ
        item(key = "equalizer_overview") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeader(
                    title = stringResource(R.string.section_equalizer),
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                ExpressiveActionRow(
                    title = stringResource(R.string.eq_graphic_title),
                    summary = stringResource(
                        R.string.eq_graphic_subtitle,
                        ps.presetName.ifBlank { stringResource(R.string.dolby_preset_default) },
                    ),
                    icon = Icons.Rounded.Equalizer,
                    position = if (caps.supportsIeq) GroupPosition.TOP else GroupPosition.SINGLE,
                    enabled = enabled && caps.supportsEqualizer,
                    onClick = onOpenEqualizer,
                    trailing = {
                        MiniFrequencySparkline(
                            bandGains = uiState.previewGains,
                            enabled = enabled && caps.supportsEqualizer,
                        )
                    },
                )

                if (caps.supportsIeq) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (enabled) 1f else 0.52f),
                        shape = groupItemShape(GroupPosition.BOTTOM),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.eq_intelligent_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.eq_intelligent_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            ExpressiveSegmentedSelector(
                                options = ieqNames,
                                selectedIndex = ps.ieqPreset.coerceIn(0, ieqNames.lastIndex),
                                enabled = enabled,
                                onSelect = onSelectIeq,
                            )
                        }
                    }
                }
            }
        }

        // 4. Sound Processing (Spatial, Dialogue, Volume Leveler)
        val showVolume = caps.supportsVolumeLeveler
        val showDialogue = caps.supportsDialogueEnhancer
        val showVirtualizers = caps.supportsVirtualizers
        val showStereo = caps.supportsStereoWidening
        val enhancementKeys = buildList {
            if (showVolume) add("volume")
            if (showDialogue) add("dialogue")
            if (showVirtualizers) {
                add("hp_virt")
                add("spk_virt")
            }
            if (showStereo) add("stereo")
        }

        if (enhancementKeys.isNotEmpty()) {
            item(key = "enhancements_section") {
                fun positionFor(key: String): GroupPosition {
                    val idx = enhancementKeys.indexOf(key)
                    return when {
                        enhancementKeys.size == 1 -> GroupPosition.SINGLE
                        idx == 0 -> GroupPosition.TOP
                        idx == enhancementKeys.lastIndex -> GroupPosition.BOTTOM
                        else -> GroupPosition.MIDDLE
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SectionHeader(
                        title = stringResource(R.string.section_enhancements),
                        modifier = Modifier.padding(bottom = 6.dp),
                    )

                    if (showVolume) {
                        ExpressiveSwitchRow(
                            title = stringResource(R.string.volume_leveler_title),
                            summary = stringResource(R.string.volume_leveler_summary),
                            icon = Icons.Rounded.VolumeUp,
                            checked = ps.volumeLevelerEnabled,
                            enabled = enabled,
                            position = positionFor("volume"),
                            onCheckedChange = onToggleVolumeLeveler,
                        )
                    }

                    if (showDialogue) {
                        ExpressiveSwitchRow(
                            title = stringResource(R.string.dialogue_enhancer_title),
                            summary = stringResource(R.string.dialogue_enhancer_summary),
                            icon = Icons.Rounded.RecordVoiceOver,
                            checked = ps.dialogueEnhancerEnabled,
                            enabled = enabled,
                            position = positionFor("dialogue"),
                            onCheckedChange = onToggleDialogueEnhancer,
                            extraContent = {
                                AnimatedVisibility(
                                    visible = ps.dialogueEnhancerEnabled && enabled,
                                    enter = expandVertically(DolbyMotion.spatialDefault()) + fadeIn(DolbyMotion.effectsDefault()),
                                    exit = shrinkVertically(DolbyMotion.spatialDefault()) + fadeOut(DolbyMotion.effectsFast()),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.dialogue_amount_label),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = "${ps.dialogueEnhancerAmount} / $dialogueMax",
                                                style = DolbyType.LabelMediumTabular,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Slider(
                                            value = ps.dialogueEnhancerAmount
                                                .coerceIn(dialogueMin, dialogueMax)
                                                .toFloat(),
                                            onValueChange = { onDialogueAmountChange(it.roundToInt()) },
                                            valueRange = dialogueMin.toFloat()..dialogueMax.toFloat(),
                                            steps = (dialogueMax - dialogueMin - 1).coerceAtLeast(0),
                                            enabled = enabled,
                                        )
                                    }
                                }
                            },
                        )
                    }

                    if (showVirtualizers) {
                        ExpressiveSwitchRow(
                            title = stringResource(R.string.virtualizer_headphone_title),
                            summary = stringResource(R.string.virtualizer_headphone_summary),
                            icon = Icons.Rounded.Headphones,
                            checked = ps.headphoneVirtualizer,
                            enabled = enabled,
                            position = positionFor("hp_virt"),
                            onCheckedChange = onToggleHeadphoneVirtualizer,
                        )

                        ExpressiveSwitchRow(
                            title = stringResource(R.string.virtualizer_speaker_title),
                            summary = stringResource(R.string.virtualizer_speaker_summary),
                            icon = Icons.Rounded.Speaker,
                            checked = ps.speakerVirtualizer,
                            enabled = enabled,
                            position = positionFor("spk_virt"),
                            onCheckedChange = onToggleSpeakerVirtualizer,
                        )
                    }

                    if (showStereo) {
                        ExpressiveSliderRow(
                            title = stringResource(R.string.stereo_widening_title),
                            summary = stringResource(R.string.stereo_widening_summary),
                            icon = Icons.Rounded.SurroundSound,
                            value = ps.stereoWideningAmount.coerceIn(stereoMin, stereoMax).toFloat(),
                            valueRange = stereoMin.toFloat()..stereoMax.toFloat(),
                            valueLabel = "${ps.stereoWideningAmount}",
                            enabled = enabled,
                            position = positionFor("stereo"),
                            onValueChange = { onStereoWideningChange(it.roundToInt()) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePillCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val bgColor by animateColorAsState(
        targetValue = when {
            selected && enabled -> MaterialTheme.colorScheme.primaryContainer
            selected -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = DolbyMotion.effectsFast(),
        label = "profile_bg",
    )
    val fgColor by animateColorAsState(
        targetValue = when {
            selected && enabled -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = DolbyMotion.effectsFast(),
        label = "profile_fg",
    )
    val corner by animateDpAsState(
        targetValue = if (selected) DolbyCorners.ExtraLarge else DolbyCorners.Large,
        animationSpec = DolbyMotion.spatialFast(),
        label = "profile_corner",
    )

    Surface(
        modifier = Modifier
            .defaultMinSize(minWidth = 92.dp, minHeight = 76.dp)
            .alpha(if (enabled) 1f else 0.52f)
            .clip(RoundedCornerShape(corner))
            .clickable(
                enabled = enabled,
                role = Role.RadioButton,
                onClick = {
                    if (!selected) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                },
            ),
        shape = RoundedCornerShape(corner),
        color = bgColor,
        contentColor = fgColor,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = if (selected) DolbyType.LabelLargeEmphasized else MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
